package com.graduacionesisamar.controlescolar.schooluser.email;

import com.graduacionesisamar.controlescolar.schooluser.event.SchoolUserCreatedEvent;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SchoolUserWelcomeEmailListenerTest {
    private static final String LOGIN_URL = "https://control.graduacionesisamar.com/";
    private static final SchoolUserCreatedEvent EVENT = new SchoolUserCreatedEvent(
            20L, "profesor@example.com", "Profesor <Prueba>", "Escuela & Prueba", "Temporal<&123"
    );

    @Test
    void sendsExactPasswordAndLoginLinkInPlainTextAndEscapedHtml() throws Exception {
        AtomicReference<MimeMessage> sent = new AtomicReference<>();
        JavaMailSenderImpl sender = new JavaMailSenderImpl() {
            @Override
            public void send(MimeMessage message) {
                sent.set(message);
            }
        };
        listener(sender).sendWelcome(EVENT);

        MimeMessage message = sent.get();
        assertNotNull(message);
        message.saveChanges();
        assertEquals("profesor@example.com", message.getAllRecipients()[0].toString());
        String plain = findBody(message, "text/plain");
        String html = findBody(message, "text/html");
        assertNotNull(plain);
        assertNotNull(html);
        assertTrue(plain.contains("Contraseña inicial: Temporal<&123"));
        assertTrue(plain.contains(LOGIN_URL));
        assertTrue(html.contains("Temporal&lt;&amp;123"));
        assertTrue(html.contains("Profesor &lt;Prueba&gt;"));
        assertTrue(html.contains("Escuela &amp; Prueba"));
        assertTrue(html.contains(LOGIN_URL));
        assertFalse(EVENT.toString().contains(EVENT.initialPassword()));
    }

    @Test
    void deliveryFailureDoesNotPropagate() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl() {
            @Override
            public void send(MimeMessage message) {
                throw new MailSendException("SMTP unavailable");
            }
        };
        assertDoesNotThrow(() -> listener(sender).sendWelcome(EVENT));
    }

    @Test
    void listenerRunsOnlyAfterCommit() throws Exception {
        TransactionalEventListener annotation = SchoolUserWelcomeEmailListener.class
                .getMethod("sendWelcome", SchoolUserCreatedEvent.class)
                .getAnnotation(TransactionalEventListener.class);
        assertNotNull(annotation);
        assertEquals(TransactionPhase.AFTER_COMMIT, annotation.phase());
        assertFalse(annotation.fallbackExecution());
    }

    private SchoolUserWelcomeEmailListener listener(JavaMailSenderImpl sender) {
        return new SchoolUserWelcomeEmailListener(sender,
                "notificaciones@example.com", "Control Escolar | ISAMAR", LOGIN_URL);
    }

    private String findBody(Part part, String mimeType) throws Exception {
        if (part.isMimeType(mimeType)) {
            return (String) part.getContent();
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                String result = findBody(multipart.getBodyPart(i), mimeType);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }
}
