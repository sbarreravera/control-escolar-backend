package com.graduacionesisamar.controlescolar.appuser.controller;

import com.graduacionesisamar.controlescolar.appuser.service.StaffPasswordRecoveryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.concurrent.RejectedExecutionException;

@RestController
@RequestMapping("/api/v1/auth/password-reset")
public class StaffPasswordRecoveryController {
    private static final Logger LOG=LoggerFactory.getLogger(StaffPasswordRecoveryController.class);
    private final StaffPasswordRecoveryService service;
    private final TaskExecutor executor;
    private final ObjectProvider<JavaMailSender> mail;
    private final boolean enabled;
    private final String from;
    private final String resetUrl;

    public StaffPasswordRecoveryController(StaffPasswordRecoveryService service,
            @Qualifier("staffRecoveryExecutor") TaskExecutor executor,
            ObjectProvider<JavaMailSender> mail,
            @Value("${app.mail.enabled:false}") boolean enabled,
            @Value("${app.mail.from-address}") String from,
            @Value("${app.mail.staff-password-reset-url:https://control.graduacionesisamar.com/#/reset-password}") String resetUrl) {
        this.service=service; this.executor=executor; this.mail=mail;
        this.enabled=enabled; this.from=from; this.resetUrl=resetUrl;
    }

    public record Request(@NotBlank @Email @Size(max=150) String email) {}
    public record Complete(@NotBlank @Size(max=43) String token, @NotBlank @Size(min=8,max=72) String password) {
        @Override public String toString() { return "Complete[redacted]"; }
    }

    @PostMapping("/request")
    public ResponseEntity<Void> request(@Valid @RequestBody Request request) {
        if (enabled) {
            try {
                executor.execute(() -> {
                    try {
                        JavaMailSender sender=mail.getIfAvailable();
                        if (sender==null) return;
                        service.request(request.email()).ifPresent(reset -> {
                            SimpleMailMessage message=new SimpleMailMessage();
                            message.setFrom(from); message.setTo(reset.email());
                            message.setSubject("Restablecer contraseña | Control Escolar ISAMAR");
                            message.setText("Recibimos una solicitud para restablecer tu contraseña de personal escolar.\n\n"
                                + resetUrl + (resetUrl.contains("?")?"&":"?") + "token=" + reset.token()
                                + "\n\nEl enlace vence en una hora y se usa una sola vez. Si no lo solicitaste, ignora el correo.");
                            sender.send(message);
                        });
                    } catch (Exception e) {
                        LOG.warn("Staff recovery request could not be processed ({})",e.getClass().getSimpleName());
                    }
                });
            } catch (RejectedExecutionException e) {
                LOG.warn("Staff recovery queue is full");
            }
        }
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/complete")
    public ResponseEntity<Void> complete(@Valid @RequestBody Complete request) {
        service.complete(request.token(),request.password());
        return ResponseEntity.noContent().build();
    }
}

@Configuration(proxyBeanMethods=false)
class StaffRecoveryExecutorConfiguration {
    @Bean("staffRecoveryExecutor")
    TaskExecutor staffRecoveryExecutor() {
        ThreadPoolTaskExecutor executor=new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1); executor.setMaxPoolSize(2);
        executor.setQueueCapacity(50); executor.setThreadNamePrefix("staff-recovery-");
        return executor;
    }
}
