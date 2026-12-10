package com.communitypulse.config;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class AiNotConfiguredException extends ErrorResponseException {

    public AiNotConfiguredException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "OPENAI_API_KEY is not configured; live embeddings and generation are unavailable"), null);
    }
}
