package com.developershub.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The outcome for one row of an imported file.
 */
@Schema(description = "The outcome of importing one row")
public class ImportResult {

    /** IMPORTED or SKIPPED. */
    private final String status;

    /** 1-based position of the row among the data rows in the file. */
    private final int row;

    /** The title, when the row had one. */
    private final String title;

    /** The id of the created opportunity, when the row was imported. */
    private final Long id;

    /** Why the row was skipped. Null when it was imported. */
    private final String reason;

    private ImportResult(String status, int row, String title, Long id, String reason) {
        this.status = status;
        this.row = row;
        this.title = title;
        this.id = id;
        this.reason = reason;
    }

    public static ImportResult imported(int row, String title, Long id) {
        return new ImportResult("IMPORTED", row, title, id, null);
    }

    public static ImportResult skipped(int row, String title, String reason) {
        return new ImportResult("SKIPPED", row, title, null, reason);
    }

    public String getStatus() {
        return status;
    }

    public int getRow() {
        return row;
    }

    public String getTitle() {
        return title;
    }

    public Long getId() {
        return id;
    }

    public String getReason() {
        return reason;
    }
}
