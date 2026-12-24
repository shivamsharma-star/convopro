package com.softmax.convo.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class FirebaseConfig {

    @Value("${firebase.credentials.path:}")
    private String credentialsPath;

    @PostConstruct
    public void init() {
        try (InputStream serviceAccount = openCredentialsStream()) {
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(serviceAccount))
                    .build();

            if (FirebaseApp.getApps().isEmpty()) {
                FirebaseApp.initializeApp(options);
                System.out.println("Firebase Admin Initialized Successfully");
            }
        } catch (Exception e) {
            throw new RuntimeException("Firebase initialization failed", e);
        }
    }

    private InputStream openCredentialsStream() throws Exception {
        if (credentialsPath != null && !credentialsPath.isBlank()) {
            Path external = Path.of(credentialsPath.trim());
            if (Files.isRegularFile(external)) {
                return new FileInputStream(external.toFile());
            }
            throw new IllegalStateException("Firebase credentials file not found at: " + external);
        }
        return new ClassPathResource("convo-dg-firebase-adminsdk-fbsvc-1ce9d17f6f.json")
                .getInputStream();
    }
}
