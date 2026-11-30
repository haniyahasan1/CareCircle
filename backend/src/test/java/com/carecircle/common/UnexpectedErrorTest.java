package com.carecircle.common;

import com.carecircle.common.error.ApiExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class UnexpectedErrorTest {

    @Test
    void aBugBecomesAPlain500WithoutInternalDetails() throws Exception {
        Method handler = ApiExceptionHandler.class.getDeclaredMethod("handleUnexpected", Exception.class);
        handler.setAccessible(true);

        ProblemDetail problem = (ProblemDetail) handler.invoke(new ApiExceptionHandler(),
                new IllegalStateException("SQL: select password_hash from users where ..."));

        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getDetail()).startsWith("Something went wrong on our side.")
                .doesNotContain("SQL").doesNotContain("password_hash");
        assertThat(problem.getProperties()).containsKey("errorId"); // to find the full error in the logs
    }
}
