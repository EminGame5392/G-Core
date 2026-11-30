// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Frame {@code GCM1.<base64url(body)>.<key-id>.<base64url(hmac)>}. The HMAC-SHA256 covers the
 * ASCII text {@code GCM1.<base64url(body)>}, so JSON needs no canonical form. The key id is
 * derived from the key and lets a receiver accept the current and the previous key.
 */
final class FrameCodec {
    static final String PREFIX = "GCM1";
    private static final String ALGORITHM = "HmacSHA256";
    private static final Pattern KEY_ID = Pattern.compile("[0-9a-f]{8}");
    private static final Pattern BASE64URL = Pattern.compile("[A-Za-z0-9_-]+");

    private final Key current;
    private final Key previous;

    private FrameCodec(Key current, Key previous) {
        this.current = current;
        this.previous = previous;
    }

    /**
     * Creates a codec.
     *
     * @param current signing key, at least 32 UTF-8 bytes
     * @param previous accepted older key, or {@code null}
     * @return codec
     */
    static FrameCodec of(char[] current, char[] previous) {
        return new FrameCodec(new Key(current), previous == null ? null : new Key(previous));
    }

    String keyId() {
        return current.id;
    }

    /**
     * Signs a body.
     *
     * @param body UTF-8 JSON body
     * @return ASCII frame
     */
    String encode(byte[] body) {
        String signed = PREFIX + '.' + Base64.getUrlEncoder().withoutPadding().encodeToString(body);
        return signed + '.' + current.id + '.'
                + Base64.getUrlEncoder().withoutPadding().encodeToString(current.mac(signed));
    }

    /**
     * Verifies a frame.
     *
     * @param frame untrusted frame
     * @return body bytes, empty when the format, key id or signature is wrong
     */
    Optional<byte[]> decode(String frame) {
        int first = frame.indexOf('.');
        int second = frame.indexOf('.', first + 1);
        int third = frame.indexOf('.', second + 1);
        if (first < 0 || second < 0 || third < 0 || frame.indexOf('.', third + 1) >= 0
                || !PREFIX.equals(frame.substring(0, first))) {
            return Optional.empty();
        }
        String body = frame.substring(first + 1, second);
        String keyId = frame.substring(second + 1, third);
        String mac = frame.substring(third + 1);
        if (!BASE64URL.matcher(body).matches() || !BASE64URL.matcher(mac).matches()
                || !KEY_ID.matcher(keyId).matches()) {
            return Optional.empty();
        }
        Key key = current.id.equals(keyId) ? current
                : previous != null && previous.id.equals(keyId) ? previous : null;
        if (key == null) {
            return Optional.empty();
        }
        try {
            byte[] expected = key.mac(frame.substring(0, second));
            byte[] actual = Base64.getUrlDecoder().decode(mac);
            if (!MessageDigest.isEqual(expected, actual)) {
                return Optional.empty();
            }
            return Optional.of(Base64.getUrlDecoder().decode(body));
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    /** UTF-8 length of a secret without creating a String copy. */
    static int utf8Length(char[] secret) {
        ByteBuffer bytes = StandardCharsets.UTF_8.encode(CharBuffer.wrap(secret));
        int length = bytes.remaining();
        Arrays.fill(bytes.array(), (byte) 0);
        return length;
    }

    private static final class Key {
        private final SecretKeySpec spec;
        private final String id;

        private Key(char[] secret) {
            ByteBuffer encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(secret));
            byte[] bytes = Arrays.copyOfRange(encoded.array(), encoded.position(), encoded.limit());
            Arrays.fill(encoded.array(), (byte) 0);
            try {
                spec = new SecretKeySpec(bytes, ALGORITHM);
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update("gcore-messaging-key-id".getBytes(StandardCharsets.US_ASCII));
                byte[] hash = digest.digest(bytes);
                StringBuilder hex = new StringBuilder();
                for (int index = 0; index < 4; index++) {
                    hex.append(String.format("%02x", hash[index] & 0xff));
                }
                id = hex.toString();
            } catch (GeneralSecurityException | IllegalArgumentException failure) {
                throw new IllegalStateException("Cannot prepare messaging key", failure);
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
        }

        private byte[] mac(String signed) {
            try {
                Mac mac = Mac.getInstance(ALGORITHM);
                mac.init(spec);
                return mac.doFinal(signed.getBytes(StandardCharsets.US_ASCII));
            } catch (GeneralSecurityException failure) {
                throw new IllegalStateException("HMAC-SHA256 is unavailable", failure);
            }
        }
    }
}
