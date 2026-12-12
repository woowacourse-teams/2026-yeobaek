package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;

@Entity
@Table(name = "ai_personas")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiPersona {

    public static final int MAX_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(name = "profile_image_key", nullable = false, length = 255)
    private String profileImageKey;

    @Column(nullable = false, columnDefinition = "text")
    private String instructions;

    public AiPersona(String name, String profileImageKey, String instructions) {
        this.name = requireName(name);
        this.profileImageKey = requireText(profileImageKey);
        this.instructions = requireText(instructions);
    }

    public void update(String name, String profileImageKey, String instructions) {
        if (name != null) {
            this.name = requireName(name);
        }
        if (profileImageKey != null) {
            this.profileImageKey = requireText(profileImageKey);
        }
        if (instructions != null) {
            this.instructions = requireText(instructions);
        }
    }

    private String requireName(String value) {
        String nameValue = requireText(value);
        if (nameValue.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("페르소나 이름은 " + MAX_NAME_LENGTH + "자 이하여야 합니다.");
        }
        return nameValue;
    }

    private String requireText(String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("페르소나 이름, 이미지, 지침은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
