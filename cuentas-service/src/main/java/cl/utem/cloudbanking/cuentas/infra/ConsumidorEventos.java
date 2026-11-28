package cl.utem.cloudbanking.cuentas.infra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.SqsClientBuilder;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

/**
 * Consume los eventos de transferencias desde Amazon SQS (o ElasticMQ en local).
 * SQS garantiza entrega "al menos una vez": un mismo mensaje puede llegar 2 veces.
 * Por eso se deduplica por eventId (UNIQUE en la tabla notificaciones) y el mensaje
 * solo se borra de la cola DESPUES de procesarlo correctamente.
 */
@Component
@ConditionalOnProperty(name = "app.sqs.habilitado", havingValue = "true")
public class ConsumidorEventos {
    private static final Logger log = LoggerFactory.getLogger(ConsumidorEventos.class);

    private final NotificacionRepositorio repo;
    private final ObjectMapper mapper;
    private final SqsClient sqs;
    private final String nombreCola;
    private volatile String urlCola;

    public ConsumidorEventos(NotificacionRepositorio repo, ObjectMapper mapper,
                             @Value("${app.sqs.cola}") String nombreCola,
                             @Value("${app.sqs.region}") String region,
                             @Value("${app.sqs.endpoint:}") String endpoint) {
        this.repo = repo;
        this.mapper = mapper;
        this.nombreCola = nombreCola;
        SqsClientBuilder b = SqsClient.builder().region(Region.of(region));
        if (endpoint != null && !endpoint.isBlank()) {
            // Emulador local (ElasticMQ): credenciales ficticias, no son secretos reales.
            b.endpointOverride(URI.create(endpoint))
             .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local", "local")));
        } else {
            // En AWS: credenciales temporales del rol IAM de la instancia EC2.
            b.credentialsProvider(DefaultCredentialsProvider.create());
        }
        this.sqs = b.build();
    }

    @Scheduled(fixedDelay = 1000, initialDelay = 5000)
    public void consumir() {
        try {
            if (urlCola == null) {
                urlCola = sqs.getQueueUrl(r -> r.queueName(nombreCola)).queueUrl();
                log.info("Consumidor SQS escuchando la cola {}", urlCola);
            }
            ReceiveMessageRequest req = ReceiveMessageRequest.builder()
                    .queueUrl(urlCola).maxNumberOfMessages(10).waitTimeSeconds(5).build();
            for (Message msg : sqs.receiveMessage(req).messages()) {
                procesar(msg);
            }
        } catch (Exception e) {
            log.warn("No se pudo leer la cola SQS ({}); se reintenta", e.getMessage());
        }
    }

    private void procesar(Message msg) {
        try {
            JsonNode ev = mapper.readTree(msg.body());
            UUID eventId = UUID.fromString(ev.path("eventId").asText());
            UUID tx = UUID.fromString(ev.path("transferenciaId").asText());
            String tipo = ev.path("tipo").asText();
            MDC.put("cid", ev.path("correlationId").asText(""));
            String detalle = String.format("Transferencia %s %s: cuenta %s -> cuenta %s, monto %s",
                    tx, ev.path("estado").asText(), ev.path("cuentaOrigen").asText(),
                    ev.path("cuentaDestino").asText(), ev.path("monto").asText());
            if (repo.registrarSiNoExiste(eventId, tx, tipo, detalle)) {
                log.info("Evento {} recibido desde SQS (eventId={}): {}", tipo, eventId, detalle);
            } else {
                log.info("Evento DUPLICADO ignorado (eventId={}) - idempotencia del consumidor", eventId);
            }
            sqs.deleteMessage(r -> r.queueUrl(urlCola).receiptHandle(msg.receiptHandle()));
        } catch (Exception e) {
            // No se borra: SQS lo volvera a entregar cuando venza el visibility timeout.
            log.error("Error procesando mensaje {}; se reintentara", msg.messageId(), e);
        } finally {
            MDC.remove("cid");
        }
    }
}
