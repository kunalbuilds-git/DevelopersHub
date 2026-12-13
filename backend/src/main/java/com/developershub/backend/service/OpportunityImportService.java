package com.developershub.backend.service;

import com.developershub.backend.dto.ImportReport;
import com.developershub.backend.dto.ImportResult;
import com.developershub.backend.dto.OpportunityRequest;
import com.developershub.backend.entity.Opportunity;
import com.developershub.backend.entity.OpportunityLevel;
import com.developershub.backend.entity.OpportunityType;
import com.developershub.backend.repository.OpportunityRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.csv.CsvMapper;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Bulk-imports opportunities from a CSV or JSON file.
 *
 * <p>Every row is validated on its own. A row that cannot be stored is
 * skipped and reported, and the rest of the file is still imported.
 */
@Service
public class OpportunityImportService {

    private static final Logger log = LoggerFactory.getLogger(OpportunityImportService.class);

    /** The columns a file may contain. The first three are required. */
    private static final List<String> KNOWN_COLUMNS =
            List.of("title", "organization", "type", "level", "deadline", "link", "tags", "description");

    /** The columns every row must have. */
    private static final List<String> REQUIRED_COLUMNS = List.of("title", "organization", "type");

    private final OpportunityService opportunityService;
    private final OpportunityRepository repository;
    private final Validator validator;
    private final CsvMapper csvMapper = new CsvMapper();
    private final ObjectMapper jsonMapper = new ObjectMapper();

    public OpportunityImportService(OpportunityService opportunityService,
                                    OpportunityRepository repository,
                                    Validator validator) {
        this.opportunityService = opportunityService;
        this.repository = repository;
        this.validator = validator;
    }

    /**
     * Imports every usable row of the uploaded file.
     *
     * @param file the uploaded CSV or JSON file
     * @return what was imported and what was skipped
     */
    public ImportReport importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("The uploaded file is empty.");
        }

        ParsedRows parsed;
        try (InputStream in = file.getInputStream()) {
            parsed = isJson(file.getOriginalFilename(), in)
                    ? readJson(in)
                    : readCsv(in);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read the file: " + e.getMessage(), e);
        }

        ImportReport report = new ImportReport(parsed.rows().size());
        report.setFileError(parsed.fileError());
        for (RawRow row : parsed.rows()) {
            report.add(importRow(row));
        }
        return report;
    }

    /** Imports one row, never throwing: a problem becomes a skipped row. */
    private ImportResult importRow(RawRow row) {
        String title = trimToNull(row.values().get("title"));

        if (row.error() != null) {
            return ImportResult.skipped(row.number(), title, row.error());
        }

        OpportunityRequest request;
        try {
            request = toRequest(row.values());
        } catch (IllegalArgumentException e) {
            return ImportResult.skipped(row.number(), title, e.getMessage());
        }

        Set<ConstraintViolation<OpportunityRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            return ImportResult.skipped(row.number(), title, describe(violations));
        }

        Opportunity opportunity = request.toOpportunity();
        try {
            if (alreadyExists(opportunity)) {
                return ImportResult.skipped(row.number(), title,
                        "An opportunity with the same title, organisation and deadline already exists.");
            }

            // create() is the admin path, so imported rows are approved at once.
            Opportunity saved = opportunityService.create(opportunity, request.getTags());
            return ImportResult.imported(row.number(), saved.getTitle(), saved.getId());
        } catch (RuntimeException e) {
            // The exception can carry SQL, table and constraint names, so it is
            // logged rather than sent to the caller.
            log.warn("Could not import row {} ({}): {}", row.number(), title, e.toString());
            return ImportResult.skipped(row.number(), title,
                    "Could not save the row. The details are in the server log.");
        }
    }

    /**
     * Whether an opportunity with this title, organisation and deadline is
     * already stored. A missing deadline only matches another missing
     * deadline, which is why the two cases are counted separately.
     */
    private boolean alreadyExists(Opportunity opportunity) {
        long count = opportunity.getDeadline() == null
                ? repository.countSameWithoutDeadline(opportunity.getTitle(), opportunity.getOrganization())
                : repository.countSameWithDeadline(opportunity.getTitle(), opportunity.getOrganization(),
                        opportunity.getDeadline());
        return count > 0;
    }

    /** Turns one row of text into a validated request. */
    private OpportunityRequest toRequest(Map<String, String> values) {
        OpportunityRequest request = new OpportunityRequest();
        request.setTitle(trimToNull(values.get("title")));
        request.setOrganization(trimToNull(values.get("organization")));
        request.setType(parseType(values.get("type")));
        request.setLevel(parseLevel(values.get("level")));
        request.setDeadline(parseDeadline(values.get("deadline")));
        request.setUrl(trimToNull(values.get("link")));
        request.setDescription(trimToNull(values.get("description")));
        request.setTags(parseTags(values.get("tags")));
        return request;
    }

    private OpportunityType parseType(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            throw new IllegalArgumentException("type is required. Allowed: " + allowed(OpportunityType.values()));
        }
        try {
            return OpportunityType.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown type '" + value + "'. Allowed: " + allowed(OpportunityType.values()));
        }
    }

    private OpportunityLevel parseLevel(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return OpportunityLevel.ANY;
        }
        try {
            return OpportunityLevel.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown level '" + value + "'. Allowed: " + allowed(OpportunityLevel.values()));
        }
    }

    /** Accepts a full date-time, or just a date, which is what a spreadsheet tends to hold. */
    private LocalDateTime parseDeadline(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException ignored) {
            // fall through to the date-only form
        }
        try {
            return LocalDate.parse(value).atStartOfDay();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "deadline '" + value + "' is not a date. Use 2027-01-31 or 2027-01-31T18:00:00.");
        }
    }

    /** Tags may be separated by commas or semicolons, and may be quoted in a CSV. */
    private Set<String> parseTags(String raw) {
        Set<String> tags = new LinkedHashSet<>();
        String value = trimToNull(raw);
        if (value == null) {
            return tags;
        }
        Arrays.stream(value.split("[;,]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(tags::add);
        return tags;
    }

    private String describe(Set<ConstraintViolation<OpportunityRequest>> violations) {
        List<String> messages = new ArrayList<>();
        for (ConstraintViolation<OpportunityRequest> violation : violations) {
            messages.add(violation.getPropertyPath() + " " + violation.getMessage());
        }
        return String.join("; ", messages);
    }

    private String allowed(Object[] values) {
        List<String> names = new ArrayList<>();
        for (Object value : values) {
            names.add(value.toString());
        }
        return String.join(", ", names);
    }

    // ---------------------------------------------------------------- CSV

    private ParsedRows readCsv(InputStream in) throws Exception {
        List<RawRow> rows = new ArrayList<>();
        List<String> header = null;
        String fileError = null;

        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
             JsonParser parser = csvMapper.createParser(reader)) {

            while (parser.nextToken() != null) {
                if (parser.currentToken() != JsonToken.START_ARRAY) {
                    continue;
                }
                List<String> fields = new ArrayList<>();
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    if (parser.currentToken() == JsonToken.VALUE_STRING
                            || parser.currentToken() == JsonToken.VALUE_NUMBER_INT
                            || parser.currentToken() == JsonToken.VALUE_NUMBER_FLOAT
                            || parser.currentToken() == JsonToken.VALUE_TRUE
                            || parser.currentToken() == JsonToken.VALUE_FALSE) {
                        fields.add(parser.getString());
                    } else {
                        fields.add(null);
                    }
                }

                if (header == null) {
                    header = normaliseHeader(fields);
                    if (header.isEmpty()) {
                        throw new IllegalArgumentException("The CSV file has no header row.");
                    }
                    checkHeader(header);
                    continue;
                }

                if (fields.size() == 1 && isBlank(fields.get(0))) {
                    continue; // a blank line
                }

                int number = rows.size() + 1;
                if (fields.size() > header.size()) {
                    rows.add(new RawRow(number, Map.of(),
                            "This row has " + fields.size() + " values but the header has "
                                    + header.size() + ". Check for an extra comma."));
                    continue;
                }
                Map<String, String> values = new LinkedHashMap<>();
                for (int i = 0; i < header.size(); i++) {
                    values.put(header.get(i), i < fields.size() ? trimToNull(fields.get(i)) : null);
                }
                rows.add(new RawRow(number, values, null));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            // A broken record (an unterminated quote, for example) stops the
            // parser. Keep the rows read so far, and say in the report that
            // the file itself could not be read past this point.
            fileError = "The file could not be read past row " + (rows.size() + 1)
                    + ": " + rootMessage(e);
            rows.add(new RawRow(rows.size() + 1, Map.of(), fileError));
        }

        if (header == null) {
            throw new IllegalArgumentException("The CSV file is empty.");
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("The file has a header row but no data rows.");
        }
        return new ParsedRows(rows, fileError);
    }

    /** Rejects a file that is missing the columns every row needs. */
    private void checkHeader(List<String> header) {
        List<String> missing = new ArrayList<>();
        for (String column : REQUIRED_COLUMNS) {
            if (!header.contains(column)) {
                missing.add(column);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "The file is missing the required column(s): " + String.join(", ", missing)
                            + ". A file needs " + String.join(", ", REQUIRED_COLUMNS)
                            + ", and may also have " + String.join(", ", KNOWN_COLUMNS) + ".");
        }
    }

    /**
     * Reads the header row.
     *
     * <p>The header is kept one cell for one column, so a value can never be
     * read into the wrong column. A header with an unnamed column or with the
     * same name twice is rejected: both would shift or overwrite the values
     * of every row without saying so.
     */
    private List<String> normaliseHeader(List<String> fields) {
        List<String> header = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            String name = fields.get(i) == null ? "" : fields.get(i).trim().toLowerCase(Locale.ROOT);
            if (name.isEmpty()) {
                throw new IllegalArgumentException(
                        "The header row has an empty column name at position " + (i + 1) + ". "
                                + "Give every column a name, or remove the column.");
            }
            if (name.equals("url")) {
                name = "link"; // the entity calls this field url
            }
            if (!seen.add(name)) {
                throw new IllegalArgumentException(
                        "The header row has the column '" + name + "' more than once. "
                                + "Every column needs a different name.");
            }
            header.add(name);
        }
        return header;
    }

    // --------------------------------------------------------------- JSON

    private ParsedRows readJson(InputStream in) throws Exception {
        JsonNode root = jsonMapper.readTree(in);
        if (root == null || root.isNull()) {
            throw new IllegalArgumentException("The JSON file is empty.");
        }
        if (!root.isArray()) {
            throw new IllegalArgumentException("The JSON file must contain an array of objects.");
        }

        List<RawRow> rows = new ArrayList<>();
        int number = 0;
        for (JsonNode element : root) {
            number++;
            if (!element.isObject()) {
                rows.add(new RawRow(number, Map.of(), "Each entry must be an object."));
                continue;
            }
            Map<String, String> values = new LinkedHashMap<>();
            element.properties().forEach(entry -> {
                String name = entry.getKey().trim().toLowerCase(Locale.ROOT);
                if (name.equals("url")) {
                    name = "link";
                }
                values.put(name, asText(entry.getValue()));
            });
            rows.add(new RawRow(number, values, null));
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("The file has no rows to import.");
        }
        return new ParsedRows(rows, null);
    }

    /** Turns a JSON value into text. Arrays become a comma separated list. */
    private String asText(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            List<String> parts = new ArrayList<>();
            node.forEach(item -> parts.add(asText(item)));
            return String.join(",", parts);
        }
        return trimToNull(node.asString());
    }

    // ------------------------------------------------------------ helpers

    /** Decides whether the file is JSON from its name, or from its first character. */
    private boolean isJson(String filename, InputStream in) {
        if (filename != null) {
            String lower = filename.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".json")) {
                return true;
            }
            if (lower.endsWith(".csv")) {
                return false;
            }
        }
        try {
            in.mark(8);
            int first = in.read();
            while (first != -1 && Character.isWhitespace(first)) {
                first = in.read();
            }
            in.reset();
            return first == '{' || first == '[';
        } catch (Exception e) {
            return false;
        }
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message.split("\\r?\\n")[0];
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** One row of the file: its number, its values, and why it cannot be read. */
    private record RawRow(int number, Map<String, String> values, String error) {
    }

    /**
     * The rows read from a file, plus a file-level error when the file itself
     * was broken part way through.
     */
    private record ParsedRows(List<RawRow> rows, String fileError) {
    }
}
