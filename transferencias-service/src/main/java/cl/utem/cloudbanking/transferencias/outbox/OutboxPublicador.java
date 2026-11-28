package cl.utem.cloudbanking.transferencias.outbox;

import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.SqsClientBuilder;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;

/**
 * Publicador del Transactional Outbox: lee los eventos pendientes de la tabla outbox y los
 * envia a Amazon SQS. Si se cae despues de enviar pero antes de marcar "publicado", el evento
 * se reenvia en la siguiente pasada -> entrega "al menos una vez"; el consumidor deduplica por eventId.
 */
@Component
@ConditionalOnProperty(name = "app.sqs.habilitado", havingValue = "true")
public class OutboxPublicador {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublicador.class);

    private final OutboxRepositorio outbox;
    private final SqsClient sqs;
    private final String nombreCola;
    private volatile String urlCola;

    public OutboxPublicador(OutboxRepositorio outbox,
                            @Value("${app.sqs.cola}") String nombreCola,
                            @Value("${app.sqs.region}") String region,
                            @Value("${app.sqs.endpoint:}") String endpoint) {
        this.outbox = outbox;
        this.nombreCola = nombreCola;
        SqsClientBuilder b = SqsClient.builder().region(Region.of(region));
        if (endpoint != null && !endpoint.isBlank()) {
            // Emulador local (ElasticMQ): credenciales ficticias, no son secretos reales.
            b.endpointOverride(URI.create(endpoint))
             .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local", "local")));
        } else {
            // En AWS: credenciales temporales del rol IAM de la instancia EC2 (sin claves en el codigo).
            b.credentialsProvider(DefaultCredentialsProvider.create());
        }
        this.sqs = b.build();
    }

    @Scheduled(fixedDelay = 2000, initialDelay = 5000)
    @Transactional
    public void publicarPendientes() {
        for (Map<String, Object> ev : outbox.pendientesParaPublicar(20)) {
            UUID id = (UUID) ev.get("id");
            String tipo = (String) ev.get("tipo");
            try {
                if (urlCola == null) {
                    urlCola = sqs.getQueueUrl(r -> r.queueName(nombreCola)).queueUrl();
                }
                String messageId = sqs.sendMessage(r -> r.queueUrl(urlCola)
                        .messageBody((String) ev.get("payload"))
                        .messageAttributes(Map.of(
                                "eventId", MessageAttributeValue.builder().dataType("String").stringValue(id.toString()).build(),
                                "tipo", MessageAttributeValue.builder().dataType("String").stringValue(tipo).build())))
                        .messageId();
                outbox.marcarPublicado(id);
                log.info("OUTBOX evento {} ({}) publicado en SQS messageId={}", tipo, id, messageId);
            } catch (Exception e) {
                outbox.registrarError(id, e.getMessage());
                log.warn("OUTBOX no se pudo publicar {} ({}): {}; se reintentara", tipo, id, e.getMessage());
                return;
            }
        }
    }
}
