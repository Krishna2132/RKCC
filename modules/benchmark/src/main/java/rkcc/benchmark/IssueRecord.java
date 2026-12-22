package rkcc.benchmark;

/**
 * Structured defect or environment blocker record compatible with the workbook {@code Issues} sheet.
 */
public record IssueRecord(
        String issueId,
        String testId,
        String config,
        String severity,
        String stage,
        String summary,
        String detail,
        String status) {
}
