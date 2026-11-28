package com.shifa.oms.manual;

import com.shifa.oms.auth.Role;
import com.shifa.oms.common.ResourceNotFoundException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The per-role user manuals.
 *
 * <p>There is one self-contained HTML manual for each staff role, generated from the master manual by
 * {@code docs/build-role-manuals.mjs} and shipped inside the application under {@code manuals/<key>.html}.
 * Each contains only what that role may use, so a manual shared with someone in another role never shows
 * what an admin (or any other role) can do. The files are NOT served as static resources: they are only
 * reachable through {@link ManualController}, which checks the caller's role.
 *
 * <p>A role's key is its name in lower case with {@code _} replaced by {@code -} (for example
 * {@code PACKING_USER} becomes {@code packing-user}). Keys are validated against the {@link Role} enum before any
 * file is opened, so a request can never name an arbitrary path.
 */
@Service
public class ManualService {

    private static final String LOCATION = "manuals/";

    /** Manuals are read once and kept: they only change with a new release. */
    private final Map<String, String> cache = new ConcurrentHashMap<>();
    private final Map<String, String> etags = new ConcurrentHashMap<>();

    /** The key of a role's manual, e.g. {@code POS_RECEPTIONIST} to {@code pos-receptionist}. */
    public static String keyOf(Role role) {
        return role.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** Every role that has a manual (all staff roles; the legacy CUSTOMER role has none). */
    public Set<String> keys() {
        Set<String> keys = new LinkedHashSet<>();
        for (Role role : Role.values()) {
            if (role != Role.CUSTOMER) {
                keys.add(keyOf(role));
            }
        }
        return keys;
    }

    /** The HTML of the manual for {@code key}; 404 for an unknown key or a missing file. */
    public String html(String key) {
        requireKnown(key);
        return cache.computeIfAbsent(key, this::load);
    }

    /** A strong validator for the manual of {@code key} (changes only when its text changes). */
    public String etag(String key) {
        return etags.computeIfAbsent(key, k -> {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(html(k).getBytes(StandardCharsets.UTF_8));
                return "\"" + HexFormat.of().formatHex(digest, 0, 16) + "\"";
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** 404 unless {@code key} names a role that has a manual (nothing from the request is used as a path). */
    public void requireKnown(String key) {
        if (key == null || !keys().contains(key)) {
            throw new ResourceNotFoundException("There is no manual for \"" + key + "\".");
        }
    }

    private String load(String key) {
        ClassPathResource resource = new ClassPathResource(LOCATION + key + ".html");
        if (!resource.exists()) {
            throw new ResourceNotFoundException("The manual for \"" + key + "\" is not installed.");
        }
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the manual for " + key, e);
        }
    }
}
