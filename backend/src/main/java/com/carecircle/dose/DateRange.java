package com.carecircle.dose;

import com.carecircle.common.error.ApiException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * An inclusive range of days in the recipient's calendar ("Nov 1 to Nov 30"), as used by the
 * history and the report. Missing ends default to the last 30 days.
 */
record DateRange(LocalDate from, LocalDate to) {

    static final int MAX_DAYS = 366;
    static final int DEFAULT_DAYS = 30;

    static DateRange of(LocalDate from, LocalDate to, ZoneId zone, Instant now) {
        LocalDate end = to != null ? to : LocalDate.ofInstant(now, zone);
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1);
        if (start.isAfter(end)) {
            throw ApiException.badRequest("'from' must be on or before 'to'");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
            throw ApiException.badRequest("The range can be at most " + MAX_DAYS + " days");
        }
        return new DateRange(start, end);
    }

    /** [midnight at the start of 'from', midnight after 'to') as UTC instants. */
    Instant startInstant(ZoneId zone) {
        return from.atStartOfDay(zone).toInstant();
    }

    Instant endInstantExclusive(ZoneId zone) {
        return to.plusDays(1).atStartOfDay(zone).toInstant();
    }
}
