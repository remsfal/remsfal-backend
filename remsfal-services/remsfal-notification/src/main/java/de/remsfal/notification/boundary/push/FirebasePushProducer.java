package de.remsfal.notification.boundary.push;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Map;

import de.remsfal.notification.control.PushProducer;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class FirebasePushProducer implements PushProducer {

    public FirebasePushProducer(@ConfigProperty(name = "fcm.service-account-path") final String path) {
        if (FirebaseApp.getApps().isEmpty()) {
            try (var in = new FileInputStream(path)) {
                FirebaseApp.initializeApp(FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(in))
                        .build());
            } catch (IOException e) {
                throw new IllegalStateException("Firebase credentials could not be loaded from " + path, e);
            }
        }
    }

    @Override
    public Result sendToken(final String token, final String title, final String body, final Map<String, String> data) {

        Message msg = Message.builder()
                .setToken(token)
                .setNotification(Notification.builder()
                        .setTitle(title)
                        .setImage("https://raw.githubusercontent.com/AnnasHossain/image-repo/main/memeImage.jpeg")
                        .setBody(body)
                        .build())
                .putAllData(data)
                .putData("icon", "https://remsfal.online/android-chrome-192x192.png")
                .build();
        return send(msg);
    }

    private Result send(final Message message) {
        try {
            FirebaseMessaging.getInstance().send(message);
            return Result.DELIVERED;
        } catch (FirebaseMessagingException e) {
            if (e.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED) {
                return Result.UNREGISTERED;
            }
            throw new PushProducer.DeliveryException("Push delivery failed", e);
        }
    }
}
