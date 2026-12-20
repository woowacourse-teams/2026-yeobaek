package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;
import yeobaek.backend.support.InvalidRequestException;

@Entity
@Table(name = "ai_personas")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiPersona {

    public static final int MAX_NAME_LENGTH = 100;

    private static final Pattern PROFILE_IMAGE_ID = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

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
        this.profileImageKey = requireProfileImageId(profileImageKey);
        this.instructions = requireText(instructions);
    }

    public void update(String name, String profileImageKey, String instructions) {
        if (name != null) {
            this.name = requireName(name);
        }
        if (profileImageKey != null) {
            this.profileImageKey = requireProfileImageId(profileImageKey);
        }
        if (instructions != null) {
            this.instructions = requireText(instructions);
        }
    }

    private String requireProfileImageId(String value) {
        if (value == null || !PROFILE_IMAGE_ID.matcher(value).matches()) {
            throw new InvalidRequestException("발급받은 AI 프로필 이미지 UUID를 사용해야 합니다.",
                    Map.of("reason", "invalid_ai_profile_image_key"));
        }
        return value;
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
