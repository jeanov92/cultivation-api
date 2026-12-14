package com.micultivo.cultivationapi.session.persistence;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Lob;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Embeddable
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionActivity {
    @NotBlank @Size(max = 255) private String name;
    @Lob @Column(name = "activity_type") private String type;
    @Min(0) private Integer effectiveMinutes;
    @Lob private String exercise;
    @Lob private String language;
    @Lob private String difficulty;
    @Min(0) @Max(4) private Integer helpLevel;
    @Lob private String resolutionStatus;
    @JdbcTypeCode(SqlTypes.JSON) private List<@NotBlank String> concepts;
    @Lob private String trainingType;
    @Lob private String danceStyle;
    @JdbcTypeCode(SqlTypes.JSON) private List<@NotBlank String> tools;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, Object> attributes;
    @Lob private String notes;

    protected SessionActivity() {}

    public SessionActivity(String name) {
        this.name = name;
    }

    public String name() { return name; }
    public Integer effectiveMinutes() { return effectiveMinutes; }

    boolean isNameOnly() {
        return type == null && effectiveMinutes == null && exercise == null && language == null
                && difficulty == null && helpLevel == null && resolutionStatus == null && concepts == null
                && trainingType == null && danceStyle == null && tools == null && attributes == null && notes == null;
    }
}
