package com.kulindu.notificationservice.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import jakarta.annotation.PostConstruct;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Firebase configuration.
 *
 * Initialises the Firebase Admin SDK on startup using a service account key file.
 * The service account JSON file is mounted into the container via Docker Compose volumes.
 *
 * For local development without a real Firebase project:
 *   - Place a placeholder firebase-service-account.json in the project root
 *   - The Notification Service will start but Firebase calls will fail gracefully
 *   - All other pipeline components (queue, MySQL) work normally
 *
 * To get a real service account key:
 *   1. Go to Firebase Console → Project Settings → Service Accounts
 *   2. Click "Generate new private key"
 *   3. Save as firebase-service-account.json in the project root
 *   4. Add firebase-service-account.json to .gitignore (never commit credentials)
 */
@Slf4j
@Configuration
public class FirebaseConfig {

    @Value("${app.firebase.credentials-path}")
    private String credentialsPath;

    @PostConstruct
    public void initFirebase() {
        if (FirebaseApp.getApps().isEmpty()) {
            try {
                InputStream credentials;

                // Try file path first (Docker deployment)
                java.io.File credFile = new java.io.File(credentialsPath);
                if (credFile.exists()) {
                    credentials = new FileInputStream(credFile);
                    log.info("Loading Firebase credentials from file: {}", credentialsPath);
                } else {
                    // Fall back to classpath (local development with test credentials)
                    credentials = getClass().getClassLoader()
                            .getResourceAsStream("firebase-service-account.json");

                    if (credentials == null) {
                        log.warn("Firebase credentials not found at '{}' or classpath. " +
                                "Firebase notifications will be simulated (logged only).", credentialsPath);
                        return;
                    }
                    log.info("Loading Firebase credentials from classpath");
                }

                FirebaseOptions options = FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(credentials))
                        .build();

                FirebaseApp.initializeApp(options);
                log.info("Firebase Admin SDK initialised successfully");

            } catch (IOException e) {
                log.warn("Could not initialise Firebase Admin SDK: {}. " +
                        "Notifications will be logged but not sent.", e.getMessage());
            }
        }
    }
}
