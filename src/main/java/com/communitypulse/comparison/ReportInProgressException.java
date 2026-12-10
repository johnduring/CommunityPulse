package com.communitypulse.comparison;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class ReportInProgressException extends ErrorResponseException {

    public ReportInProgressException() {
        super(HttpStatus.CONFLICT,
                ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "A live report generation is already in progress"),
                null);
    }
}
