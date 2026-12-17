package com.developershub.backend.controller;

import com.developershub.backend.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bulk importing opportunities from a CSV or JSON file.
 *
 * <p>Every fixture here is obviously fake. The real sample file the user
 * copies from lives in docs/sample-opportunities.csv.
 */
class OpportunityImportTests extends IntegrationTestBase {

    private static final String HEADER = "title,organization,type,level,deadline,link,tags,description\n";

    private String admin;
    private String user;

    @BeforeEach
    void signIn() {
        admin = adminToken("admin@test.dev");
        user = register("user@test.dev");
    }

    /** Builds a multipart upload of the given text. */
    private ResponseEntity<Map<String, Object>> upload(String filename, String content, String token) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return filename;
            }
        });

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (token != null) {
            headers.setBearerAuth(token);
        }

        return rest.exchange("/api/opportunities/import", HttpMethod.POST,
                new HttpEntity<>(body, headers), (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> results(Map<String, Object> body) {
        return (List<Map<String, Object>>) body.get("results");
    }

    private String statusOf(Map<String, Object> body, int row) {
        return (String) results(body).get(row - 1).get("status");
    }

    private String reasonOf(Map<String, Object> body, int row) {
        return (String) results(body).get(row - 1).get("reason");
    }

    @Test
    void importsEveryRowOfAValidCsv() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Alpha Hack,Alpha Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/a,java,First row\n"
                + "Beta Internship,Beta Org,INTERNSHIP,INTERMEDIATE,2027-02-01T10:00:00,https://example.com/b,java;backend,Second row\n"
                + "Gamma Event,Gamma Org,EVENT,,2027-03-01T10:00:00,https://example.com/c,,Third row\n", admin);

        assertEquals(200, response.getStatusCode().value());
        Map<String, Object> body = response.getBody();
        assertEquals(3, ((Number) body.get("total")).intValue());
        assertEquals(3, ((Number) body.get("imported")).intValue());
        assertEquals(0, ((Number) body.get("skipped")).intValue());
        assertEquals("IMPORTED", statusOf(body, 1));
        assertEquals("IMPORTED", statusOf(body, 3));

        // Imported rows are visible in the public listing, approved.
        List<Map<String, Object>> listed = listContent(null);
        assertEquals(3, listed.size());
        assertTrue(listed.stream().allMatch(row -> "APPROVED".equals(row.get("status"))));
    }

    @Test
    void anInvalidRowIsSkippedAndTheRestAreStillImported() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Good One,Good Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/g,,ok\n"
                + "Bad Type,Bad Org,HACKATON,BEGINNER,2027-01-01T10:00:00,https://example.com/b,,bad type\n"
                + "Bad Date,Bad Org,PROGRAM,ANY,not-a-date,https://example.com/d,,bad date\n"
                + "Missing Title,,INTERNSHIP,ANY,2027-01-01T10:00:00,https://example.com/m,,missing title\n"
                + "Also Good,Good Org,EVENT,ADVANCED,2027-05-01T10:00:00,https://example.com/a2,,ok\n", admin);

        assertEquals(200, response.getStatusCode().value());
        Map<String, Object> body = response.getBody();
        assertEquals(5, ((Number) body.get("total")).intValue());
        assertEquals(2, ((Number) body.get("imported")).intValue());
        assertEquals(3, ((Number) body.get("skipped")).intValue());

        assertEquals("IMPORTED", statusOf(body, 1));
        assertEquals("SKIPPED", statusOf(body, 2));
        assertTrue(reasonOf(body, 2).contains("unknown type"), reasonOf(body, 2));
        assertEquals("SKIPPED", statusOf(body, 3));
        assertTrue(reasonOf(body, 3).contains("not a date"), reasonOf(body, 3));
        assertEquals("SKIPPED", statusOf(body, 4));
        assertNotNull(reasonOf(body, 4));
        assertEquals("IMPORTED", statusOf(body, 5));
    }

    @Test
    void aRowWithAnExtraColumnIsSkippedWithoutStoppingTheImport() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Good One,Good Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/g,java,ok\n"
                + "Stray Comma,Bad Org,PROGRAM,ANY,2027-01-01T10:00:00,https://example.com/s,,oops,EXTRA\n"
                + "Also Good,Good Org,EVENT,ADVANCED,2027-05-01T10:00:00,https://example.com/a2,,ok\n", admin);

        Map<String, Object> body = response.getBody();
        assertEquals(3, ((Number) body.get("total")).intValue());
        assertEquals(2, ((Number) body.get("imported")).intValue());
        assertEquals(1, ((Number) body.get("skipped")).intValue());
        assertEquals("SKIPPED", statusOf(body, 2));
        assertTrue(reasonOf(body, 2).contains("extra comma"), reasonOf(body, 2));
    }

    @Test
    void duplicatesAreSkipped() {
        // First import two rows.
        ResponseEntity<Map<String, Object>> first = upload("opportunities.csv", HEADER
                + "Same Title,Same Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/s,,first\n"
                + "Other Title,Other Org,PROGRAM,ANY,2027-02-01T10:00:00,https://example.com/o,,other\n", admin);
        assertEquals(2, ((Number) first.getBody().get("imported")).intValue());

        // Import the same file again, plus a repeat inside the file itself.
        ResponseEntity<Map<String, Object>> second = upload("opportunities.csv", HEADER
                + "same title,same org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/s,,repeat of row 1\n"
                + "Other Title,Other Org,PROGRAM,ANY,2027-02-01T10:00:00,https://example.com/o,,repeat of row 2\n"
                + "Brand New,New Org,EVENT,ANY,2027-03-01T10:00:00,https://example.com/n,,new\n", admin);

        Map<String, Object> body = second.getBody();
        assertEquals(3, ((Number) body.get("total")).intValue());
        assertEquals(1, ((Number) body.get("imported")).intValue());
        assertEquals(2, ((Number) body.get("skipped")).intValue());
        assertEquals("SKIPPED", statusOf(body, 1));
        assertTrue(reasonOf(body, 1).contains("already exists"), reasonOf(body, 1));
        assertEquals("SKIPPED", statusOf(body, 2));
        assertEquals("IMPORTED", statusOf(body, 3));

        // Nothing was stored twice.
        assertEquals(3, listContent(null).size());
    }

    @Test
    void duplicatesWithNoDeadlineAreSkipped() {
        // The duplicate key is title + organisation + deadline. A listing with no
        // deadline matches another one with no deadline, so this exercises the
        // separate no-deadline lookup rather than the deadline one.
        ResponseEntity<Map<String, Object>> first = upload("opportunities.csv", HEADER
                + "No Deadline Event,Same Org,EVENT,BEGINNER,,https://example.com/a,,\n"
                + "Other Event,Other Org,EVENT,BEGINNER,,https://example.com/b,,\n", admin);
        assertEquals(2, ((Number) first.getBody().get("imported")).intValue());

        ResponseEntity<Map<String, Object>> second = upload("opportunities.csv", HEADER
                + "no deadline event,same org,EVENT,BEGINNER,,https://example.com/c,,\n", admin);

        assertEquals(0, ((Number) second.getBody().get("imported")).intValue());
        assertEquals(1, ((Number) second.getBody().get("skipped")).intValue());
        assertEquals("SKIPPED", statusOf(second.getBody(), 1));
        assertTrue(reasonOf(second.getBody(), 1).contains("already exists"), reasonOf(second.getBody(), 1));

        // The repeat was not stored a second time.
        assertEquals(2, listContent(null).size());
    }

    @Test
    void aFileMissingARequiredColumnIsRejected() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv",
                "title,organization,level\n"
                + "Missing Type,Acme,BEGINNER\n", admin);

        assertEquals(400, response.getStatusCode().value());
        String detail = String.valueOf(response.getBody().get("detail"));
        assertTrue(detail.contains("required column"), detail);
        assertTrue(detail.contains("type"), detail);
        assertEquals(0, listContent(null).size());
    }

    @Test
    void anUnknownLevelIsSkippedWithAReason() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Weird Level,Acme,HACKATHON,EXPERT,2027-01-01T10:00:00,https://example.com/a,,\n", admin);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(0, ((Number) response.getBody().get("imported")).intValue());
        assertEquals(1, ((Number) response.getBody().get("skipped")).intValue());
        assertEquals("SKIPPED", statusOf(response.getBody(), 1));
        assertTrue(reasonOf(response.getBody(), 1).contains("unknown level"), reasonOf(response.getBody(), 1));
        assertEquals(0, listContent(null).size());
    }

    @Test
    void aRowWithoutATypeIsSkippedWithAReason() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "No Type,Acme,,BEGINNER,2027-01-01T10:00:00,https://example.com/a,,\n", admin);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(0, ((Number) response.getBody().get("imported")).intValue());
        assertEquals(1, ((Number) response.getBody().get("skipped")).intValue());
        assertEquals("SKIPPED", statusOf(response.getBody(), 1));
        assertTrue(reasonOf(response.getBody(), 1).contains("type is required"), reasonOf(response.getBody(), 1));
        assertEquals(0, listContent(null).size());
    }

    @Test
    void aUrlHeaderIsImportedAsTheLinkColumn() {
        // "url" is accepted as an alias for the "link" column.
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv",
                "title,organization,type,url\n"
                + "Aliased URL,Acme,HACKATHON,https://example.com/aliased\n", admin);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(1, ((Number) response.getBody().get("imported")).intValue());

        List<Map<String, Object>> listed = listContent(null);
        assertEquals(1, listed.size());
        assertEquals("https://example.com/aliased", listed.get(0).get("url"));
    }

    @Test
    void quotedCommaSeparatedTagsBecomeSeparateTags() {
        // The cell is quoted, so it is one field that holds two tags.
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Comma Tags,Acme,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/a,\"java,backend\",ok\n",
                admin);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(1, ((Number) response.getBody().get("imported")).intValue());

        List<Map<String, Object>> listed = listContent(null);
        assertEquals(1, listed.size());
        Set<String> tagNames = ((List<Map<String, Object>>) listed.get(0).get("tags"))
                .stream().map(t -> (String) t.get("name")).collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of("java", "backend"), tagNames);
    }

    @Test
    void theSameTitleAndOrganizationWithDifferentDeadlinesAreBothImported() {
        // The deadline is part of the duplicate key, so a different deadline is
        // a different listing as far as the importer is concerned.
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Same Name,Same Org,EVENT,BEGINNER,2027-01-01T10:00:00,https://example.com/a,,\n"
                + "Same Name,Same Org,EVENT,BEGINNER,2027-02-01T10:00:00,https://example.com/b,,\n", admin);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(2, ((Number) response.getBody().get("imported")).intValue());
        assertEquals(0, ((Number) response.getBody().get("skipped")).intValue());
        assertEquals(2, listContent(null).size());
    }

    @Test
    void importsJson() {
        String json = """
                [
                  {"title":"Json One","organization":"Json Org","type":"HACKATHON","level":"BEGINNER",
                   "deadline":"2027-01-01T10:00:00","link":"https://example.com/1","tags":["java","backend"],
                   "description":"first"},
                  {"title":"Json Two","organization":"Json Org","type":"INTERNSHIP",
                   "deadline":"2027-02-01","link":"https://example.com/2","tags":"java",
                   "description":"second"}
                ]
                """;

        ResponseEntity<Map<String, Object>> response = upload("opportunities.json", json, admin);

        Map<String, Object> body = response.getBody();
        assertEquals(2, ((Number) body.get("total")).intValue());
        assertEquals(2, ((Number) body.get("imported")).intValue());
        assertEquals(0, ((Number) body.get("skipped")).intValue());
        assertEquals(2, listContent(null).size());
    }

    @Test
    void aBadJsonRowIsSkippedAndTheRestAreStillImported() {
        String json = """
                [
                  {"title":"Json One","organization":"Json Org","type":"HACKATHON","deadline":"2027-01-01T10:00:00"},
                  {"title":"Json Bad","organization":"Json Org","type":"NOT_A_TYPE","deadline":"2027-01-01T10:00:00"},
                  {"title":"Json Three","organization":"Json Org","type":"EVENT","deadline":"2027-03-01T10:00:00"}
                ]
                """;

        ResponseEntity<Map<String, Object>> response = upload("opportunities.json", json, admin);

        Map<String, Object> body = response.getBody();
        assertEquals(3, ((Number) body.get("total")).intValue());
        assertEquals(2, ((Number) body.get("imported")).intValue());
        assertEquals(1, ((Number) body.get("skipped")).intValue());
        assertEquals("SKIPPED", statusOf(body, 2));
        assertTrue(reasonOf(body, 2).contains("unknown type"), reasonOf(body, 2));
    }

    @Test
    void aFileThatIsNeitherCsvNorJsonIsRejected() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.txt", "not a data file", admin);

        assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void anEmptyFileIsRejected() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", "", admin);

        assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void aNonAdminCannotImport() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Nope,Nope Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/n,,no\n", user);

        assertEquals(403, response.getStatusCode().value());
        assertEquals(0, listContent(null).size());
    }

    @Test
    void anAnonymousCallerCannotImport() {
        ResponseEntity<Map<String, Object>> response = upload("opportunities.csv", HEADER
                + "Nope,Nope Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/n,,no\n", null);

        assertEquals(401, response.getStatusCode().value());
    }

    @Test
    void aBrokenCsvKeepsTheRowsReadBeforeTheBreakAndReportsAFileError() {
        // The third row has an unterminated quote, which stops the parser.
        String broken = HEADER
                + "First Good,First Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/1,,ok\n"
                + "Second Good,Second Org,PROGRAM,ANY,2027-02-01T10:00:00,https://example.com/2,,ok\n"
                + "\"Third Broken,Third Org,EVENT,ANY,2027-03-01T10:00:00,https://example.com/3,,ok\n";

        ResponseEntity<Map<String, Object>> response = upload("broken.csv", broken, admin);

        assertEquals(200, response.getStatusCode().value());
        Map<String, Object> body = response.getBody();

        // The rows that were read before the break are still imported.
        assertEquals(2, ((Number) body.get("imported")).intValue());
        assertEquals(2, listContent(null).size(), "both good rows must be stored");

        // The file itself is reported as broken, with the row it broke on.
        String fileError = (String) body.get("fileError");
        assertNotNull(fileError, "a broken file must set fileError");
        assertTrue(fileError.contains("row 3"), fileError);

        // And the broken row is listed as skipped, so it is easy to find.
        assertEquals("SKIPPED", statusOf(body, 3));
        assertTrue(reasonOf(body, 3).contains("could not be read"), reasonOf(body, 3));
    }

    @Test
    void aHeaderWithTheSameColumnTwiceIsRejected() {
        // Two columns called "type" would leave one value silently overwriting
        // the other, so the file is refused instead.
        ResponseEntity<Map<String, Object>> response = upload("duplicate.csv",
                "title,organization,type,type\n"
                        + "Row One,Org,HACKATHON,EVENT\n", admin);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(0, listContent(null).size());
    }

    @Test
    void aHeaderWithAnEmptyColumnIsRejected() {
        ResponseEntity<Map<String, Object>> response = upload("empty-column.csv",
                "title,organization,,type\n"
                        + "Row One,Org,HACKATHON,PROGRAM\n", admin);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(0, listContent(null).size());
    }

    @Test
    void anEmptyHeaderColumnCannotShiftTheValuesOfARow() {
        // The blank third column used to be dropped, which moved every later
        // value one column to the left: the row imported with the type read
        // from the blank column and the level read from the type column.
        ResponseEntity<Map<String, Object>> response = upload("shift.csv",
                "title,organization,,type,level\n"
                        + "Row One,Org,HACKATHON,PROGRAM,BEGINNER\n", admin);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(0, listContent(null).size(),
                "no row may be stored when the header cannot be mapped safely");
    }

    @Test
    void aRowThatCannotBeSavedIsReportedWithoutInternalDetails() {
        // A NUL byte passes validation but PostgreSQL refuses to store it, so
        // the row fails while it is being saved.
        String row = "Bad\0Title,Bad Org,HACKATHON,BEGINNER,2027-01-01T10:00:00,https://example.com/b,,bad\n";

        ResponseEntity<Map<String, Object>> response = upload("nul.csv", HEADER + row, admin);

        assertEquals(200, response.getStatusCode().value());
        Map<String, Object> body = response.getBody();
        assertEquals(0, ((Number) body.get("imported")).intValue());
        assertEquals(1, ((Number) body.get("skipped")).intValue());

        String reason = reasonOf(body, 1);
        assertNotNull(reason);
        // The reason must not carry database or implementation details.
        assertTrue(reason.contains("Could not save the row"), reason);
        assertFalse(reason.toLowerCase(Locale.ROOT).contains("sql"), reason);
        assertFalse(reason.toLowerCase(Locale.ROOT).contains("opportunity"), reason);
        assertFalse(reason.toLowerCase(Locale.ROOT).contains("constraint"), reason);
        assertFalse(reason.toLowerCase(Locale.ROOT).contains("exception"), reason);
    }

    @Test
    void theSampleFileImportsCleanly() throws Exception {
        Path sample = Path.of("..", "docs", "sample-opportunities.csv");
        assertTrue(Files.exists(sample), "the sample file should be at " + sample.toAbsolutePath());

        ResponseEntity<Map<String, Object>> response = upload("sample-opportunities.csv",
                Files.readString(sample, StandardCharsets.UTF_8), admin);

        Map<String, Object> body = response.getBody();
        assertEquals(3, ((Number) body.get("total")).intValue());
        assertEquals(3, ((Number) body.get("imported")).intValue());
        assertEquals(0, ((Number) body.get("skipped")).intValue(), "the sample file must import without errors");

        // Every row is clearly marked as fake.
        List<Map<String, Object>> listed = listContent(null);
        assertEquals(3, listed.size());
        listed.forEach(row ->
                assertTrue(String.valueOf(row.get("title")).startsWith("EXAMPLE ONLY"),
                        "sample rows must be labelled EXAMPLE ONLY"));

        // The columns were read the way the sample intends.
        Map<String, Object> first = listed.stream()
                .filter(row -> String.valueOf(row.get("title")).contains("Delete Me"))
                .findFirst().orElseThrow();
        assertEquals("HACKATHON", first.get("type"));
        assertEquals("BEGINNER", first.get("level"));
        assertEquals("2027-01-31T18:00:00", first.get("deadline"));
        assertEquals("https://example.com/EXAMPLE-ONLY-hackathon", first.get("url"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tags = (List<Map<String, Object>>) first.get("tags");
        assertEquals(2, tags.size(), "the semicolon separated tags should become two tags");

        // The row with no deadline still imported.
        Map<String, Object> noDeadline = listed.stream()
                .filter(row -> String.valueOf(row.get("title")).contains("Open Source"))
                .findFirst().orElseThrow();
        assertEquals(null, noDeadline.get("deadline"));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> listContent(String query) {
        ResponseEntity<Map<String, Object>> response = rest.exchange(
                "/api/opportunities" + (query == null ? "" : query),
                HttpMethod.GET,
                new HttpEntity<>(headers(null)),
                (Class<Map<String, Object>>) (Class<?>) Map.class);
        return (List<Map<String, Object>>) response.getBody().get("content");
    }
}
