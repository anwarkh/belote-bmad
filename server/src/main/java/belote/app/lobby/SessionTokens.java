package belote.app.lobby;

import java.security.SecureRandom;
import java.util.Base64;

/** Opaque random session tokens: 32 random bytes in base64url without padding (AD-7). */
public final class SessionTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private SessionTokens() {
    }

    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
