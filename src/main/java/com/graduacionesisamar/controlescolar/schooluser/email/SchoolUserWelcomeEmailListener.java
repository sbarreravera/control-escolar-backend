package com.graduacionesisamar.controlescolar.schooluser.email;

import com.graduacionesisamar.controlescolar.schooluser.event.SchoolUserCreatedEvent;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.mail", name = "enabled", havingValue = "true")
public class SchoolUserWelcomeEmailListener {
    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String fromName;
    private final String loginUrl;

    public SchoolUserWelcomeEmailListener(
            JavaMailSender mailSender,
            @Value("${app.mail.from-address}") String fromAddress,
            @Value("${app.mail.from-name}") String fromName,
            @Value("${app.mail.school-user-login-url:${MAIL_SCHOOL_USER_LOGIN_URL:https://control.graduacionesisamar.com/}}") String loginUrl
    ) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.loginUrl = loginUrl;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendWelcome(SchoolUserCreatedEvent event) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message, true, StandardCharsets.UTF_8.name()
            );
            helper.setFrom(fromAddress, fromName);
            helper.setTo(event.recipientEmail());
            helper.setSubject("Bienvenido a Control Escolar | ISAMAR");
            helper.setText(buildPlainText(event), buildHtml(event));
            mailSender.send(message);
            log.info("School user welcome email sent for user {}", event.userId());
        } catch (Exception exception) {
            // Mail exceptions may contain the original message, including the password.
            log.warn("School user {} created, but welcome email failed ({})",
                    event.userId(), exception.getClass().getSimpleName());
        }
    }

    private String buildPlainText(SchoolUserCreatedEvent event) {
        return """
                Hola, %s:

                Tu cuenta de Control Escolar para %s está activa.

                Usuario: %s
                Contraseña inicial: %s

                Ingresa al sistema:
                %s

                Estos datos son personales. No compartas este correo ni tu contraseña.
                Si no esperabas esta cuenta, comunícate con tu institución.

                Powered by Estudio Digital ISAMAR
                """.formatted(event.fullName(), event.schoolName(),
                event.recipientEmail(), event.initialPassword(), loginUrl);
    }

    private String buildHtml(SchoolUserCreatedEvent event) {
        return """
                <!doctype html>
                <html lang="es">
                <body style="margin:0;padding:24px;background:#f4f6f9;font-family:Arial,sans-serif;color:#1f2937;">
                  <div style="max-width:640px;margin:0 auto;background:#fff;border:1px solid #e5e7eb;border-radius:12px;padding:28px;">
                    <p style="color:#4f46e5;font-weight:700;font-size:13px;">CONTROL ESCOLAR | ISAMAR</p>
                    <h1 style="font-size:24px;">Bienvenido a Control Escolar</h1>
                    <p>Hola, <strong>%s</strong>.</p>
                    <p>Tu cuenta para <strong>%s</strong> está activa.</p>
                    <div style="background:#eef2ff;padding:18px;border:1px solid #c7d2fe;border-radius:10px;">
                      <p style="color:#3730a3;font-weight:700;">DATOS DE ACCESO</p>
                      <p><strong>Usuario:</strong> %s</p>
                      <p><strong>Contraseña inicial:</strong> <span style="white-space:pre-wrap;">%s</span></p>
                    </div>
                    <p style="margin:28px 0;"><a href="%s" style="display:inline-block;background:#4f46e5;color:#fff;text-decoration:none;padding:12px 18px;border-radius:8px;font-weight:700;">Ingresar al sistema</a></p>
                    <p>Si el botón no funciona, copia este enlace: %s</p>
                    <p style="font-size:13px;color:#64748b;">Estos datos son personales. No compartas este correo ni tu contraseña. Si no esperabas esta cuenta, comunícate con tu institución.</p>
                    <div style="margin-top:30px;padding-top:20px;border-top:1px solid #e5e7eb;text-align:center;color:#475569;">Powered by Estudio Digital <strong>ISAMAR</strong></div>
                  </div>
                </body>
                </html>
                """.formatted(escape(event.fullName()), escape(event.schoolName()),
                escape(event.recipientEmail()), escape(event.initialPassword()),
                escape(loginUrl), escape(loginUrl));
    }

    private String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
