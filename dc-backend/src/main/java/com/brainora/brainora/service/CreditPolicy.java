package com.brainora.brainora.service;

import java.math.BigDecimal;

/**
 * The ONE place that decides how many credits an upload earns.
 *
 * uploadNumber = how many times this same file has now been uploaded
 *                (1 = the first/original upload).
 *
 *   1st upload (original)      -> 5
 *   2nd upload (1st duplicate) -> half of 5      = 2.5
 *   3rd upload and every later -> 1 (flat minimum)
 *
 * To change the rules, edit only this class.
 */
public final class CreditPolicy {

    public static final BigDecimal ORIGINAL_UPLOAD = new BigDecimal("5.00");
    public static final BigDecimal SECOND_UPLOAD = new BigDecimal("2.50");
    public static final BigDecimal MINIMUM = new BigDecimal("1.00");

    private CreditPolicy() {
    }

    public static BigDecimal creditsForUpload(int uploadNumber) {
        if (uploadNumber <= 1) {
            return ORIGINAL_UPLOAD;
        }
        if (uploadNumber == 2) {
            return SECOND_UPLOAD;
        }
        return MINIMUM;
    }
}