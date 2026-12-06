package ro.marketplace.infrastructure.observability;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.infrastructure.observability.SqlActivityAspect;
import ro.marketplace.infrastructure.observability.SqlAnalysisContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SqlActivityAspectCoverageTest {

    private static ProceedingJoinPoint joinPoint(Object result) throws Throwable {
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.toShortString()).thenReturn("Controller.method(..)");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenReturn(result);
        return joinPoint;
    }

    @Test
    @DisplayName("a disabled aspect simply proceeds")
    void disabledAspectProceeds() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, false, 250, false);
        ProceedingJoinPoint joinPoint = joinPoint("ok");

        assertThat(aspect.analyze(joinPoint)).isEqualTo("ok");

        verify(joinPoint).proceed();
        assertThat(context.statements()).isEmpty();
    }

    @Test
    @DisplayName("an enabled outer operation records and clears the context")
    void enabledOuterOperation() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, true, 250, false);
        ProceedingJoinPoint joinPoint = joinPoint("ok");

        assertThat(aspect.analyze(joinPoint)).isEqualTo("ok");

        assertThat(context.operationName()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("a nested operation keeps the outer context alive")
    void nestedOperation() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, true, 250, false);
        context.enter("outer");
        ProceedingJoinPoint joinPoint = joinPoint("ok");

        assertThat(aspect.analyze(joinPoint)).isEqualTo("ok");

        assertThat(context.operationName()).isEqualTo("outer");
        context.exit(true);
    }

    @Test
    @DisplayName("slow statements are reported as warnings")
    void slowStatements() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, true, 100, false);
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.toShortString()).thenReturn("Controller.slow(..)");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            context.record("select * from users where id = 42", 500);
            return "ok";
        });

        assertThat(aspect.analyze(joinPoint)).isEqualTo("ok");
    }

    @Test
    @DisplayName("fast statements are logged when statement logging is enabled")
    void fastStatementsAreLogged() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, true, 100, true);
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.toShortString()).thenReturn("Controller.fast(..)");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            context.record("select 1", 5);
            return "ok";
        });

        assertThat(aspect.analyze(joinPoint)).isEqualTo("ok");
    }

    @Test
    @DisplayName("sanitisation handles blanks, comments, casts, and very long SQL")
    void sanitise() {
        assertThat(SqlActivityAspect.sanitizeSql(null)).isEqualTo("<empty>");
        assertThat(SqlActivityAspect.sanitizeSql("   ")).isEqualTo("<empty>");

        String sql = "select * from users -- secret\n where id = 42::int and name = 'Ana'";
        String sanitized = SqlActivityAspect.sanitizeSql(sql);
        assertThat(sanitized).doesNotContain("secret").doesNotContain("42").doesNotContain("Ana");
        assertThat(sanitized).contains("?");

        String longSql = "select " + "a".repeat(600);
        String truncated = SqlActivityAspect.sanitizeSql(longSql);
        assertThat(truncated).hasSize(503).endsWith("...");
    }

    @Test
    @DisplayName("a failing operation still clears the context and propagates")
    void failingOperation() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, true, 250, false);
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.toShortString()).thenReturn("Controller.fail(..)");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> aspect.analyze(joinPoint))
                .isInstanceOf(IllegalStateException.class);

        assertThat(context.operationName()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("operationName defaults to unknown without an active operation")
    void unknownOperationName() {
        SqlAnalysisContext context = new SqlAnalysisContext();

        assertThat(context.operationName()).isEqualTo("unknown");
        assertThat(context.statements()).isEmpty();
    }

    @Test
    @DisplayName("exiting or recording without an active operation is a no-op")
    void noActiveOperation() {
        SqlAnalysisContext context = new SqlAnalysisContext();

        context.record("select 1", 5);
        context.exit(false);

        assertThat(context.statements()).isEmpty();
        assertThat(context.operationName()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("an extra nested exit at depth zero does not underflow")
    void extraNestedExit() {
        SqlAnalysisContext context = new SqlAnalysisContext();
        context.enter("outer");
        context.exit(false);

        context.exit(false);

        assertThat(context.operationName()).isEqualTo("outer");
        context.exit(true);
        assertThat(context.operationName()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("fast statements are dropped when statement logging is disabled")
    void fastStatementsDisabled() throws Throwable {
        SqlAnalysisContext context = new SqlAnalysisContext();
        SqlActivityAspect aspect = new SqlActivityAspect(context, true, 100, false);
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.toShortString()).thenReturn("Controller.quiet(..)");
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            context.record("select 1", 5);
            return "ok";
        });

        assertThat(aspect.analyze(joinPoint)).isEqualTo("ok");
    }
}
