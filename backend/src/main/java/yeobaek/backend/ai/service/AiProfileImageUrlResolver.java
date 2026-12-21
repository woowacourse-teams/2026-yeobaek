package yeobaek.backend.ai.service;

import org.springframework.stereotype.Component;
import yeobaek.backend.support.storage.S3StorageProperties;

@Component
public class AiProfileImageUrlResolver {

    private final String publicBaseUrl;
    private final S3StorageProperties storage;

    public AiProfileImageUrlResolver(S3StorageProperties properties) {
        this.storage = properties;
        this.publicBaseUrl = properties.publicBaseUrl().replaceAll("/+$", "");
    }

    public String resolve(String profileImageKey) {
        if (profileImageKey == null) {
            return null;
        }
        return publicBaseUrl + "/" + storage.aiProfileImageKey(profileImageKey);
    }
}
