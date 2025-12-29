package com.quma.mjpeg.mqtt;

import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.config.EnableIntegration;
import org.springframework.integration.core.MessageProducer;
import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory;
import org.springframework.integration.mqtt.core.MqttPahoClientFactory;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.integration.mqtt.support.DefaultPahoMessageConverter;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;

@Configuration
@EnableIntegration
public class MQTTConfig {

    private static final String MQTT_BROKER = "ssl://localhost:8883";
    private static final String TOPIC = "topic/cam/preview";

    private final Map<Integer, List<byte[]>> frameChunks = new ConcurrentHashMap<>();

    @Bean
    public AtomicReference<byte[]> latestImage() {
        return new AtomicReference<>();
    }

    @Bean
    public MqttPahoClientFactory mqttClientFactory() throws Exception {
        DefaultMqttPahoClientFactory factory = new DefaultMqttPahoClientFactory();
        MqttConnectOptions options = new MqttConnectOptions();
        options.setServerURIs(new String[]{MQTT_BROKER});
        options.setCleanSession(true);

        SSLContext sslContext = SSLContext.getInstance("TLS");

        KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
        trustStore.load(null);

        try (InputStream ca =getClass().getClassLoader().getResourceAsStream("certs/ca.crt")) {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            trustStore.setCertificateEntry("ca-cert", cf.generateCertificate(ca));
        }

        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);

        sslContext.init(null, tmf.getTrustManagers(), null);

        options.setSocketFactory(sslContext.getSocketFactory());

        factory.setConnectionOptions(options);
        return factory;
    }

    @Bean
    public MessageChannel mqttInputChannel() {
        return new DirectChannel();
    }

    @Bean
    public MessageProducer inbound(MqttPahoClientFactory factory) {
        MqttPahoMessageDrivenChannelAdapter adapter =
                new MqttPahoMessageDrivenChannelAdapter(
                        "mjpeg-service", factory, TOPIC);
        DefaultPahoMessageConverter converter = new DefaultPahoMessageConverter();
        converter.setPayloadAsBytes(true);   // 🔥 THIS is the key
        adapter.setConverter(converter);
        adapter.setQos(0);
        adapter.setOutputChannel(mqttInputChannel());
        return adapter;
    }


    @Bean
    @ServiceActivator(inputChannel = "mqttInputChannel")
    public MessageHandler handler() {

        return message -> {

            Object payloadObj = message.getPayload();

            if (!(payloadObj instanceof byte[] payload)) {
                System.out.println("Non-binary payload ignored");
                return;
            }

            if (payload.length < 3) {
                System.out.println("Invalid payload length");
                return;
            }

            int frameId     = payload[0] & 0xFF;
            int chunkIndex  = payload[1] & 0xFF;
            int totalChunks = payload[2] & 0xFF;

            byte[] chunkData = Arrays.copyOfRange(payload, 3, payload.length);

            frameChunks.putIfAbsent(
                frameId,
                Collections.synchronizedList(
                    new ArrayList<>(Collections.nCopies(totalChunks, null))
                )
            );

            List<byte[]> chunks = frameChunks.get(frameId);

            // Safety check
            if (chunkIndex >= chunks.size()) {
                System.out.println("Chunk index out of bounds");
                return;
            }

            chunks.set(chunkIndex, chunkData);

            System.out.printf(
                "Frame %d → chunk %d/%d (size=%d)%n",
                frameId,
                chunkIndex + 1,
                totalChunks,
                chunkData.length
            );

            // Check if frame complete
            if (chunks.stream().allMatch(Objects::nonNull)) {

                int frameSize = chunks.stream().mapToInt(b -> b.length).sum();
                byte[] fullFrame = new byte[frameSize];

                int pos = 0;
                for (byte[] c : chunks) {
                    System.arraycopy(c, 0, fullFrame, pos, c.length);
                    pos += c.length;
                }

                latestImage().set(fullFrame);
                frameChunks.remove(frameId);

                System.out.printf(
                    "✅ Reassembled frame %d (total=%d bytes)%n",
                    frameId,
                    fullFrame.length
                );
            }
        };
    }

    }
