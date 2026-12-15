package ro.marketplace.infrastructure.observability.coverage;

import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import ro.marketplace.infrastructure.observability.SqlAnalysisContext;
import ro.marketplace.infrastructure.observability.SqlDataSourceConfig;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SqlDataSourceConfigCoverageTest {

    @Test
    @DisplayName("the configuration can be instantiated")
    void instantiate() {
        assertThat(new SqlDataSourceConfig()).isNotNull();
    }

    @Test
    @DisplayName("a disabled analysis leaves every bean untouched")
    void disabled() {
        BeanPostProcessor processor = SqlDataSourceConfig.sqlAnalysisDataSourcePostProcessor(
                new SqlAnalysisContext(), false);
        DataSource dataSource = mock(DataSource.class);

        assertThat(processor.postProcessAfterInitialization(dataSource, "dataSource"))
                .isSameAs(dataSource);
    }

    @Test
    @DisplayName("non-datasource beans are left untouched")
    void nonDataSource() {
        BeanPostProcessor processor = SqlDataSourceConfig.sqlAnalysisDataSourcePostProcessor(
                new SqlAnalysisContext(), true);
        Object bean = new Object();

        assertThat(processor.postProcessAfterInitialization(bean, "bean")).isSameAs(bean);
    }

    @Test
    @DisplayName("already proxied or analysis datasources are not wrapped twice")
    void skipsWrappedDataSources() {
        BeanPostProcessor processor = SqlDataSourceConfig.sqlAnalysisDataSourcePostProcessor(
                new SqlAnalysisContext(), true);
        DataSource dataSource = mock(DataSource.class);

        assertThat(processor.postProcessAfterInitialization(dataSource, "SqlDataSource"))
                .isSameAs(dataSource);
        assertThat(processor.postProcessAfterInitialization(dataSource, "ForeignProxyDataSource"))
                .isSameAs(dataSource);
    }

    @Test
    @DisplayName("an ordinary datasource is wrapped and records executed queries")
    void wrapsAndRecords() {
        SqlAnalysisContext context = new SqlAnalysisContext();
        BeanPostProcessor processor = SqlDataSourceConfig.sqlAnalysisDataSourcePostProcessor(context, true);
        DataSource dataSource = mock(DataSource.class);

        Object result = processor.postProcessAfterInitialization(dataSource, "dataSource");

        assertThat(result).isInstanceOf(ProxyDataSource.class);
        context.enter("test");
        QueryExecutionListener listener = ((ProxyDataSource) result).getProxyConfig().getQueryListener();

        ExecutionInfo executionInfo = mock(ExecutionInfo.class);
        when(executionInfo.getElapsedTime()).thenReturn(12L);
        QueryInfo queryInfo = mock(QueryInfo.class);
        when(queryInfo.getQuery()).thenReturn("select 1");

        listener.beforeQuery(executionInfo, List.of(queryInfo));
        listener.afterQuery(executionInfo, List.of(queryInfo));

        assertThat(context.statements()).singleElement()
                .satisfies(statement -> assertThat(statement.sql()).isEqualTo("select 1"));
    }
}
