package io.throughline.agentcontext;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.beans.factory.DisposableBean;

/**
 * 运行期上下文数据源的持有者（技术方案 §9.4 存储隔离）。
 *
 * <p>刻意不把 {@link DataSource} 暴露成 Spring Bean：一旦容器里出现第二个数据源，
 * Spring Boot 的业务数据源自动配置会整体退场。这里只暴露持有者，由它提供独立连接池并负责关闭。
 */
public final class AgentContextDataSource implements DisposableBean {

    private final HikariDataSource dataSource;

    public AgentContextDataSource(HikariDataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 独立连接池。 */
    public DataSource dataSource() {
        return dataSource;
    }

    @Override
    public void destroy() {
        dataSource.close();
    }
}
