package belote.app.table;

import java.security.SecureRandom;
import java.util.Base64;

/** Opaque random table ids: 16 random bytes in base64url without padding (convention Identifiants). */
public final class TableIds {

    private static final SecureRandom RANDOM = new SecureRandom();

    private TableIds() {
    }

    public static String newId() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
