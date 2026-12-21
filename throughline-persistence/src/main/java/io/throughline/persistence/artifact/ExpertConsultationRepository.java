package io.throughline.persistence.artifact;

import com.fasterxml.jackson.core.type.TypeReference;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.persistence.support.SqlTime;
import io.throughline.workflow.ConsultationTrigger;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 专家咨询记录存储。处置历史只追加（技术方案 §7.4、§11.4）。
 */
@Repository
public class ExpertConsultationRepository {

    private static final TypeReference<Set<String>> STRING_SET = new TypeReference<>() {
    };
    private static final TypeReference<List<ExpertConsultation.DispositionEntry>> HISTORY = new TypeReference<>() {
    };

    private final JdbcClient jdbcClient;
    private final JsonCodec jsonCodec;

    public ExpertConsultationRepository(JdbcClient jdbcClient, JsonCodec jsonCodec) {
        this.jdbcClient = jdbcClient;
        this.jsonCodec = jsonCodec;
    }

    @Transactional
    public void save(String projectId, ExpertConsultation consultation) {
        jdbcClient.sql("""
                        INSERT INTO throughline.expert_consultation
                            (project_id, consultation_id, trigger, topic, question, advice, rationale, risks,
                             related_requirement_ids, related_section_keys, introduces_new_decision, history, created_at)
                        VALUES (:projectId, :consultationId, :trigger, :topic, :question, :advice, :rationale, :risks,
                                CAST(:relatedRequirements AS jsonb), CAST(:relatedSections AS jsonb),
                                :introducesNewDecision, CAST(:history AS jsonb), :createdAt)
                        ON CONFLICT (project_id, consultation_id) DO UPDATE SET history = EXCLUDED.history
                        """)
                .param("projectId", projectId)
                .param("consultationId", consultation.consultationId())
                .param("trigger", consultation.trigger().name())
                .param("topic", consultation.topic())
                .param("question", consultation.question())
                .param("advice", consultation.advice())
                .param("rationale", consultation.rationale())
                .param("risks", consultation.risks())
                .param("relatedRequirements", jsonCodec.toJson(consultation.relatedRequirementIds()))
                .param("relatedSections", jsonCodec.toJson(consultation.relatedSectionKeys()))
                .param("introducesNewDecision", consultation.introducesNewDecision())
                .param("history", jsonCodec.toJson(consultation.history()))
                .param("createdAt", SqlTime.of(consultation.createdAt()))
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<ExpertConsultation> find(String projectId, String consultationId) {
        return jdbcClient.sql("""
                        SELECT consultation_id, trigger, topic, question, advice, rationale, risks,
                               related_requirement_ids, related_section_keys, introduces_new_decision, history, created_at
                        FROM throughline.expert_consultation
                        WHERE project_id = :projectId AND consultation_id = :consultationId
                        """)
                .param("projectId", projectId)
                .param("consultationId", consultationId)
                .query(this::map)
                .optional();
    }

    @Transactional(readOnly = true)
    public List<ExpertConsultation> findByProject(String projectId) {
        return jdbcClient.sql("""
                        SELECT consultation_id, trigger, topic, question, advice, rationale, risks,
                               related_requirement_ids, related_section_keys, introduces_new_decision, history, created_at
                        FROM throughline.expert_consultation
                        WHERE project_id = :projectId
                        ORDER BY created_at, consultation_id
                        """)
                .param("projectId", projectId)
                .query(this::map)
                .list();
    }

    private ExpertConsultation map(ResultSet rs, int rowNum) throws SQLException {
        return new ExpertConsultation(
                rs.getString("consultation_id"),
                ConsultationTrigger.valueOf(rs.getString("trigger")),
                rs.getString("topic"),
                rs.getString("question"),
                rs.getString("advice"),
                rs.getString("rationale"),
                rs.getString("risks"),
                jsonCodec.fromJson(rs.getString("related_requirement_ids"), STRING_SET),
                jsonCodec.fromJson(rs.getString("related_section_keys"), STRING_SET),
                rs.getBoolean("introduces_new_decision"),
                jsonCodec.fromJson(rs.getString("history"), HISTORY),
                rs.getTimestamp("created_at").toInstant());
    }
}