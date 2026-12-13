package com.developershub.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * What happened during a bulk import: how many rows were read, how many were
 * stored, and why each row that was not stored was skipped.
 */
@Schema(description = "The result of a bulk opportunity import")
public class ImportReport {

    /** How many data rows the file contained. */
    private final int total;

    /** How many rows were stored. */
    private int imported;

    /** How many rows were skipped. */
    private int skipped;

    /** One entry per data row, in file order. */
    private final List<ImportResult> results = new ArrayList<>();

    /**
     * Set when the file itself was broken, for example a row with an
     * unterminated quote. Rows read before that point are still reported.
     */
    private String fileError;

    public ImportReport(int total) {
        this.total = total;
    }

    public void add(ImportResult result) {
        results.add(result);
        if ("IMPORTED".equals(result.getStatus())) {
            imported++;
        } else {
            skipped++;
        }
    }

    public int getTotal() {
        return total;
    }

    public int getImported() {
        return imported;
    }

    public int getSkipped() {
        return skipped;
    }

    public List<ImportResult> getResults() {
        return results;
    }

    public String getFileError() {
        return fileError;
    }

    public void setFileError(String fileError) {
        this.fileError = fileError;
    }
}
