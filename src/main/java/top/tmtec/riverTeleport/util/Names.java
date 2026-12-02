package top.tmtec.riverTeleport.util;

/**
 * Shared validation for user supplied names (homes / warps).
 */
public final class Names {

    private Names() {
    }

    /**
     * Trims {@code raw}; returns the cleaned name when it is non-empty and no
     * longer than {@code maxLength}, otherwise {@code null}.
     */
    public static String sanitize(String raw, int maxLength) {
        if (raw == null) {
            return null;
        }
        String name = raw.trim();
        if (name.isEmpty() || name.length() > maxLength) {
            return null;
        }
        return name;
    }
}
