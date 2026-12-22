package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.application.context.ClarificationExchange;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 澄清问答存储：问题只追加，回答按问答编号更新（技术方案 §7.1）。
 */
@Repository
public class ClarificationExchangeRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public ClarificationExchangeRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, ClarificationExchange exchange) {
        jdbcClient.sql("""
                        INSERT INTO throughline.clarification_exchange
                            (project_id, exchange_id, question_id, question, reason, options, impact, recommendation,
                             allows_undecided, answer, answered_by, asked_at, answered_at)
                        VALUES (:projectId, :exchangeId, :questionId, :question, :reason, CAST(:options AS jsonb),
                                :impact, :recommendation, :allowsUndecided, :answer, :answeredBy, :askedAt, :answeredAt)
                        ON CONFLICT (project_id, exchange_id) DO UPDATE
                            SET answer = EXCLUDED.answer,
                                answered_by = EXCLUDED.answered_by,
                                answered_at = EXCLUDED.answered_at
                        """)
                .param("projectId", projectId)
                .param("exchangeId", exchange.exchangeId())
                .param("questionId", exchange.questionId())
                .param("question", exchange.question())
                .param("reason", exchange.reason())
                .param("options", jsonCodec.toJson(exchange.options()))
                .param("impact", exchange.impact())
                .param("recommendation", exchange.recommendation())
                .param("allowsUndecided", exchange.allowsUndecided())
                .param("answer", exchange.answer())
                .param("answeredBy", exchange.answeredBy())
                .param("askedAt", SqlTime.of(exchange.askedAt()))
                .param("answeredAt", SqlTime.of(exchange.answeredAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public List<ClarificationExchange> findByProject(String projectId) {
        return jdbcClient.sql("""
                        SELECT exchange_id, question_id, question, reason, options, impact, recommendation,
                               allows_undecided, answer, answered_by, asked_at, answered_at
                        FROM throughline.clarification_exchange
                        WHERE project_id = :projectId
                        ORDER BY asked_at, exchange_id
                        """)
                .param("projectId", projectId)
                .query(this::map)
                .list();
    }

    private ClarificationExchange map(ResultSet rs, int rowNum) throws SQLException {
        Timestamp answeredAt = rs.getTimestamp("answered_at");
        return new ClarificationExchange(
                rs.getString("exchange_id"),
                rs.getString("question_id"),
                rs.getString("question"),
                rs.getString("reason"),
                jsonCodec.fromJson(rs.getString("options"), STRING_LIST),
                rs.getString("impact"),
                rs.getString("recommendation"),
                rs.getBoolean("allows_undecided"),
                rs.getString("answer"),
                rs.getString("answered_by"),
                rs.getTimestamp("asked_at").toInstant(),
                answeredAt == null ? null : answeredAt.toInstant());
    }
}
