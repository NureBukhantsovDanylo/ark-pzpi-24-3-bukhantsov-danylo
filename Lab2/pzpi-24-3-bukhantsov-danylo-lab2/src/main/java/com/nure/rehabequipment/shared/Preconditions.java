package com.nure.rehabequipment.shared;

import org.springframework.http.HttpStatus;

public final class Preconditions {
    private Preconditions() {}

    public static void match(String header, long version) {
        if (header == null)
            throw new ApiException(
                    HttpStatus.PRECONDITION_REQUIRED,
                    "precondition_required",
                    "Supply the current ETag in If-Match.");
        if (!header.equals("\"" + version + "\"")) throw stale();
    }

    public static ApiException stale() {
        return new ApiException(
                HttpStatus.PRECONDITION_FAILED, "stale_version", "The resource has changed.");
    }
}
