package org.minervascholar.starter.testing;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultMatcher;

public final class ProblemResultMatchers {

    private ProblemResultMatchers() {
    }

    public static ResultMatcher problem(HttpStatus status, String type) {
        return allOf(
                status().is(status.value()),
                content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON),
                jsonPath("$.type", is(type)),
                jsonPath("$.detail", not(emptyOrNullString()))
        );
    }

    public static ResultMatcher problem(HttpStatus status, String type, String detailFragment) {
        return allOf(
                problem(status, type),
                jsonPath("$.detail", containsString(detailFragment))
        );
    }

    private static ResultMatcher allOf(ResultMatcher... matchers) {
        return result -> {
            for (ResultMatcher matcher : matchers) {
                matcher.match(result);
            }
        };
    }
}
