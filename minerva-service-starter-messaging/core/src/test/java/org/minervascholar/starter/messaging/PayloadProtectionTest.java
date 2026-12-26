package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.messaging.MessagingProperties.TopicSecretKeys;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class PayloadProtectionTest {

    private static final MessageTopic TOPIC = MessageTopic.commands("notification.email.v1").protectedContent();
    private static final MessageTopic OPEN_TOPIC = MessageTopic.commands("notification.email.v1");
    private static final String EVENT_ID = "3f0c8f0e-5a55-4c0c-9a53-0c9b5a1f7d21";
    private static final String EVENT_TYPE = "notification.email.send";
    private static final String OTHER_EVENT_ID = "3f0c8f0e-5a55-4c0c-9a53-0c9b5a1f7d22";
    private static final String OTHER_EVENT_TYPE = "notification.email.cancel";
    private static final String OLD_ID = "2026-12";
    private static final String NEW_ID = "2027-03";
    private static final String OLD_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    private static final String NEW_KEY = key(1);
    private static final String KEY_FRAGMENT = OLD_KEY.substring(8, 24);
    private static final String SECRET = "temporary-password";

    // Gerado fora do Java, para fixar o formato que um serviço sem o starter também precisa seguir.
    private static final String CONTRACT_CIPHERTEXT = "ZGVmZ2hpamtsbW5vMzmqAxSZOv9KB33S+BULjjG1aXjvTt9Q0bDAPZ6Bn2rgjC2wI2D6doTeCF6OMb2gaT+6mhc+HIUcQisvn+TMQ2ZU4Ks=";
    private static final String CONTRACT_PAYLOAD = "{\"template\":\"password\",\"value\":\"temporary-password\"}";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final JsonNode PAYLOAD = JSON.readTree(CONTRACT_PAYLOAD);

    private final PayloadProtection protection = protection(OLD_ID, entry(OLD_ID, OLD_KEY));

    @Test
    void readsTheFormatOfTheContract() {
        assertThat(protection.reveal(TOPIC, EVENT_ID, EVENT_TYPE, encrypted(OLD_ID, CONTRACT_CIPHERTEXT))).isEqualTo(PAYLOAD);
    }

    @Test
    void hidesTheWholePayload() {
        JsonNode first = protect(protection);
        JsonNode second = protect(protection);

        assertThat(first.propertyNames()).containsExactly("keyId", "ciphertext");
        assertThat(first.get("keyId").asString()).isEqualTo(OLD_ID);
        assertThat(first.toString()).doesNotContain(SECRET);
        assertThat(first).isNotEqualTo(second);
        assertThat(reveal(protection, first)).isEqualTo(PAYLOAD);
    }

    @Test
    void keepsReadingTheMessagesWhileTheKeyIsReplaced() {
        PayloadProtection both = protection(OLD_ID, entry(OLD_ID, OLD_KEY), entry(NEW_ID, NEW_KEY));
        PayloadProtection publishingWithTheNew = protection(NEW_ID, entry(OLD_ID, OLD_KEY), entry(NEW_ID, NEW_KEY));
        PayloadProtection onlyTheNew = protection(NEW_ID, entry(NEW_ID, NEW_KEY));

        JsonNode withTheOld = protect(both);
        assertThat(reveal(protection, withTheOld)).isEqualTo(PAYLOAD);
        assertThat(reveal(publishingWithTheNew, withTheOld)).isEqualTo(PAYLOAD);

        JsonNode withTheNew = protect(publishingWithTheNew);
        assertThat(withTheNew.get("keyId").asString()).isEqualTo(NEW_ID);
        assertThat(reveal(both, withTheNew)).isEqualTo(PAYLOAD);
        assertThat(reveal(onlyTheNew, withTheNew)).isEqualTo(PAYLOAD);
        assertUnreadable(onlyTheNew, EVENT_ID, EVENT_TYPE, withTheOld);
    }

    @Test
    void refusesAContentThatWasChangedOrMovedToAnotherMessage() {
        JsonNode original = protect(protection);
        byte[] content = Base64.getDecoder().decode(original.get("ciphertext").asString());
        byte[] changed = content.clone();
        changed[changed.length - 1] ^= 1;

        assertUnreadable(protection, OTHER_EVENT_ID, EVENT_TYPE, original);
        assertUnreadable(protection, EVENT_ID, OTHER_EVENT_TYPE, original);
        assertUnreadable(protection, EVENT_ID, EVENT_TYPE, encrypted(OLD_ID, encode(changed)));
        assertUnreadable(protection, EVENT_ID, EVENT_TYPE, encrypted(OLD_ID, encode(Arrays.copyOf(content, 20))));
        assertUnreadable(protection, EVENT_ID, EVENT_TYPE, encrypted(OLD_ID, "not base64"));
        assertUnreadable(protection(OLD_ID, entry(OLD_ID, NEW_KEY)), EVENT_ID, EVENT_TYPE, original);
    }

    @Test
    void refusesAnOpenContentWithoutShowingIt() {
        assertUnreadable(protection, EVENT_ID, EVENT_TYPE, PAYLOAD);
        assertUnreadable(protection, EVENT_ID, EVENT_TYPE, ((ObjectNode) protect(protection)).put("value", SECRET));
    }

    @ParameterizedTest
    @ValueSource(strings = {SECRET, "", "[\"" + SECRET + "\"]", "\"" + SECRET + "\"", "{\"value\":\"" + SECRET})
    void refusesAnEncryptedContentThatIsNotAnObjectWithoutShowingIt(String content) throws Exception {
        assertUnreadable(protection, EVENT_ID, EVENT_TYPE, encrypted(OLD_ID, encryptOutsideTheStarter(content)));
    }

    @Test
    void ignoresSpacesAroundTheIdsAndTheKeys() {
        PayloadProtection spaced = protection(" " + OLD_ID + " ", " " + OLD_ID + " = " + OLD_KEY + " ");

        assertThat(reveal(protection, protect(spaced))).isEqualTo(PAYLOAD);
    }

    @Test
    void refusesWhenTheCodeAndTheConfigurationDisagree() {
        PayloadProtection withoutKeys = new PayloadProtection(Map.of());

        assertThatIllegalStateException().isThrownBy(() -> protect(withoutKeys)).withMessageContaining(TOPIC.name());
        assertThatIllegalStateException()
                .isThrownBy(() -> protection.protect(OPEN_TOPIC, EVENT_ID, EVENT_TYPE, PAYLOAD))
                .withMessageContaining("protectedContent()");
        assertThat(withoutKeys.protect(OPEN_TOPIC, EVENT_ID, EVENT_TYPE, PAYLOAD)).isSameAs(PAYLOAD);
    }

    @ParameterizedTest
    @MethodSource("invalidKeys")
    void refusesInvalidKeysWithoutShowingThem(String topic, TopicSecretKeys keys) {
        assertThatIllegalStateException()
                .isThrownBy(() -> new PayloadProtection(Map.of(topic, keys)))
                .withNoCause()
                .withMessageContaining(topic)
                .satisfies(error -> assertThat(error.getMessage()).doesNotContain(KEY_FRAGMENT));
        assertThat(keys.toString()).doesNotContain(KEY_FRAGMENT);
    }

    static Stream<Arguments> invalidKeys() {
        String topic = TOPIC.name();
        return Stream.of(
                Arguments.of(topic, new TopicSecretKeys("", List.of())),
                Arguments.of(topic, new TopicSecretKeys("", List.of(entry(OLD_ID, OLD_KEY)))),
                Arguments.of(topic, new TopicSecretKeys(NEW_ID, List.of(entry(OLD_ID, OLD_KEY)))),
                Arguments.of(topic, new TopicSecretKeys(OLD_ID, List.of(OLD_KEY))),
                Arguments.of(topic, new TopicSecretKeys(OLD_KEY, List.of(OLD_KEY))),
                Arguments.of(topic, new TopicSecretKeys(OLD_ID, List.of(OLD_ID + OLD_KEY))),
                Arguments.of(topic, new TopicSecretKeys(OLD_ID, List.of(entry(OLD_ID, OLD_KEY.substring(4))))),
                Arguments.of(topic, new TopicSecretKeys(OLD_ID, List.of(entry(OLD_ID, "*" + OLD_KEY)))),
                Arguments.of(topic, new TopicSecretKeys(OLD_ID, List.of(entry(OLD_ID, OLD_KEY), entry(OLD_ID, NEW_KEY)))),
                Arguments.of("notification", new TopicSecretKeys(OLD_ID, List.of(entry(OLD_ID, OLD_KEY))))
        );
    }

    private static void assertUnreadable(PayloadProtection protection, String eventId, String eventType, JsonNode payload) {
        assertThatExceptionOfType(UnreadablePayloadException.class)
                .isThrownBy(() -> protection.reveal(TOPIC, eventId, eventType, payload))
                .withNoCause()
                .withMessageContaining(eventId)
                .satisfies(error -> assertThat(error.getMessage()).doesNotContain(SECRET));
    }

    private static JsonNode protect(PayloadProtection protection) {
        return protection.protect(TOPIC, EVENT_ID, EVENT_TYPE, PAYLOAD);
    }

    private static JsonNode reveal(PayloadProtection protection, JsonNode payload) {
        return protection.reveal(TOPIC, EVENT_ID, EVENT_TYPE, payload);
    }

    private static PayloadProtection protection(String current, String... keys) {
        return new PayloadProtection(Map.of(TOPIC.name(), new TopicSecretKeys(current, List.of(keys))));
    }

    private static String encryptOutsideTheStarter(String content) throws GeneralSecurityException {
        byte[] nonce = new byte[12];
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.ENCRYPT_MODE,
                new SecretKeySpec(Base64.getDecoder().decode(OLD_KEY), "AES"),
                new GCMParameterSpec(128, nonce)
        );
        cipher.updateAAD((EVENT_ID + ":" + EVENT_TYPE).getBytes(StandardCharsets.UTF_8));
        byte[] encrypted = cipher.doFinal(content.getBytes(StandardCharsets.UTF_8));
        return encode(ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array());
    }

    private static JsonNode encrypted(String keyId, String ciphertext) {
        return JSON.createObjectNode().put("keyId", keyId).put("ciphertext", ciphertext);
    }

    private static String entry(String id, String key) {
        return id + "=" + key;
    }

    private static String key(int value) {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) value);
        return encode(key);
    }

    private static String encode(byte[] content) {
        return Base64.getEncoder().encodeToString(content);
    }
}
