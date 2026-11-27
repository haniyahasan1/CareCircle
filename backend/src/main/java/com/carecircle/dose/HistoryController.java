package com.carecircle.dose;

import com.carecircle.common.security.CurrentUserId;
import com.carecircle.dose.HistoryService.HistoryPage;
import com.carecircle.dose.HistoryService.HistoryQuery;
import com.carecircle.dose.HistoryService.Outcome;
import com.carecircle.dose.ReportService.Report;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Dose history and the adherence report. Any member of the circle can see both. */
@RestController
class HistoryController {

    private final HistoryService historyService;
    private final ReportService reportService;

    HistoryController(HistoryService historyService, ReportService reportService) {
        this.historyService = historyService;
        this.reportService = reportService;
    }

    /** GET /api/circles/7/history?from=2026-11-01&to=2026-11-30&medicationId=3&status=MISSED&page=0 */
    @GetMapping("/api/circles/{circleId}/history")
    public HistoryPage history(@CurrentUserId Long userId, @PathVariable Long circleId,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               @RequestParam(required = false) Long medicationId,
                               @RequestParam(required = false) Long caregiverId,
                               @RequestParam(required = false) Outcome status,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "25") int size) {
        return historyService.history(userId, circleId,
                new HistoryQuery(from, to, medicationId, caregiverId, status, page, size));
    }

    /** GET /api/circles/7/report?from=2026-11-01&to=2026-11-30 (default: the last 30 days) */
    @GetMapping("/api/circles/{circleId}/report")
    public Report report(@CurrentUserId Long userId, @PathVariable Long circleId,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.report(userId, circleId, from, to);
    }
}
