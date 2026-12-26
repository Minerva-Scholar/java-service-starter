package org.minervascholar.starter.messaging;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.minervascholar.starter.messaging.MessagingProperties.TopicSecretKeys;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class PayloadProtection {

    private static final String KEY_ID = "keyId";
    private static final String CIPHERTEXT = "ciphertext";
    private static final Pattern KEY_ID_FORMAT = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,31}");
    private static final String KEY_ALGORITHM = "AES";
    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BYTES = 16;

    private final Map<String, KeyRing> keyRings = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public PayloadProtection(Map<String, TopicSecretKeys> secretKeys) {
        secretKeys.forEach((topic, keys) -> keyRings.put(topic, keyRing(topic, keys)));
    }

    public void requireConsistent(MessageTopic topic) {
        if (topic.isProtected() && !keyRings.containsKey(topic.name())) {
            throw new IllegalStateException(
                    "Topic '" + topic + "' is protected, but minerva.messaging.secret-keys has no key for it."
            );
        }
        if (!topic.isProtected() && keyRings.containsKey(topic.name())) {
            throw new IllegalStateException(
                    "Topic '" + topic + "' has a secret key, but the code does not declare it with protectedContent()."
            );
        }
    }

    public JsonNode protect(MessageTopic topic, String eventId, String eventType, JsonNode payload) {
        requireConsistent(topic);
        if (!topic.isProtected()) {
            return payload;
        }
        KeyRing keyRing = keyRings.get(topic.name());
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, keyRing.currentKey(), nonce, eventId, eventType)
                    .doFinal(jsonMapper.writeValueAsBytes(payload));
            byte[] content = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
            return jsonMapper.createObjectNode()
                    .put(KEY_ID, keyRing.current())
                    .put(CIPHERTEXT, Base64.getEncoder().encodeToString(content));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("AES-256-GCM is not available.", exception);
        }
    }

    public JsonNode reveal(MessageTopic topic, String eventId, String eventType, JsonNode payload) {
        requireConsistent(topic);
        if (!topic.isProtected()) {
            return payload;
        }
        String keyId = payload.path(KEY_ID).asString("");
        String ciphertext = payload.path(CIPHERTEXT).asString("");
        if (keyId.isEmpty() || ciphertext.isEmpty() || payload.size() != 2) {
            throw unreadable(topic, eventId, "it is not encrypted");
        }
        SecretKey key = keyRings.get(topic.name()).keys().get(keyId);
        if (key == null) {
            throw unreadable(topic, eventId, "this service does not have the key that encrypted it");
        }
        JsonNode content = parse(topic, eventId, decrypt(topic, eventId, eventType, key, ciphertext));
        if (!content.isObject()) {
            throw unreadable(topic, eventId, "the content is not a JSON object");
        }
        return content;
    }

    private JsonNode parse(MessageTopic topic, String eventId, byte[] content) {
        try {
            return jsonMapper.readTree(content);
        } catch (JacksonException exception) {
            throw unreadable(topic, eventId, "the content is not valid JSON");
        }
    }

    // As causas não acompanham o erro, porque a mensagem delas pode citar o conteúdo.
    private byte[] decrypt(MessageTopic topic, String eventId, String eventType, SecretKey key, String ciphertext) {
        try {
            byte[] content = Base64.getDecoder().decode(ciphertext);
            if (content.length < NONCE_BYTES + TAG_BYTES) {
                throw unreadable(topic, eventId, "the encrypted content is incomplete");
            }
            byte[] nonce = Arrays.copyOf(content, NONCE_BYTES);
            return cipher(Cipher.DECRYPT_MODE, key, nonce, eventId, eventType)
                    .doFinal(content, NONCE_BYTES, content.length - NONCE_BYTES);
        } catch (IllegalArgumentException | GeneralSecurityException exception) {
            throw unreadable(topic, eventId, "it was changed or encrypted with another key");
        }
    }

    // O eventId e o eventType são autenticados, para que o conteúdo de uma mensagem não sirva em outra.
    private static Cipher cipher(int mode, SecretKey key, byte[] nonce, String eventId, String eventType)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
        cipher.init(mode, key, new GCMParameterSpec(TAG_BYTES * Byte.SIZE, nonce));
        cipher.updateAAD((eventId + ":" + eventType).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static UnreadablePayloadException unreadable(MessageTopic topic, String eventId, String reason) {
        return new UnreadablePayloadException(
                "Payload of message '" + eventId + "' in topic '" + topic + "' could not be read: " + reason + "."
        );
    }

    // Os erros citam a posição, porque uma chave escrita sem o id seria tomada por ele.
    private static KeyRing keyRing(String topic, TopicSecretKeys secretKeys) {
        requireTopicName(topic);
        String current = secretKeys.current().trim();
        Map<String, SecretKey> keys = new HashMap<>();
        int position = 0;
        for (String entry : secretKeys.keys()) {
            position++;
            int separator = entry.indexOf('=');
            String keyId = separator < 0 ? "" : entry.substring(0, separator).trim();
            if (!KEY_ID_FORMAT.matcher(keyId).matches()) {
                throw invalid(topic, "key " + position + " must follow <id>=<base64>, with an id of up to 32 characters");
            }
            if (keys.put(keyId, secretKey(topic, position, entry.substring(separator + 1).trim())) != null) {
                throw invalid(topic, "key " + position + " repeats the id of another key");
            }
        }
        if (keys.isEmpty()) {
            throw invalid(topic, "no key was given");
        }
        if (!keys.containsKey(current)) {
            throw invalid(topic, "'current' must be the id of one of the keys");
        }
        return new KeyRing(current, Map.copyOf(keys));
    }

    private static void requireTopicName(String topic) {
        try {
            MessageTopic.events(topic);
        } catch (IllegalArgumentException exception) {
            throw invalid(topic, "the name must be a topic written between brackets, as \"[notification.email.v1]\"");
        }
    }

    private static SecretKey secretKey(String topic, int position, String value) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException exception) {
            throw invalid(topic, "key " + position + " is not valid base64");
        }
        if (key.length != KEY_BYTES) {
            throw invalid(topic, "key " + position + " must have " + KEY_BYTES + " bytes");
        }
        return new SecretKeySpec(key, KEY_ALGORITHM);
    }

    private static IllegalStateException invalid(String topic, String reason) {
        return new IllegalStateException("Invalid minerva.messaging.secret-keys for '" + topic + "': " + reason + ".");
    }

    private record KeyRing(String current, Map<String, SecretKey> keys) {

        SecretKey currentKey() {
            return keys.get(current);
        }
    }
}
