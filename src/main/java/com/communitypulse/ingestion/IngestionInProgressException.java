package com.communitypulse.ingestion;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class IngestionInProgressException extends ErrorResponseException {

    public IngestionInProgressException() {
        super(HttpStatus.CONFLICT,
                ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "An ingestion run is already in progress"),
                null);
    }
}
