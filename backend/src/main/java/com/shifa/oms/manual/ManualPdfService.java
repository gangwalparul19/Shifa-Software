package com.shifa.oms.manual;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hands out signed links to the PDF copies of the per-role user manuals.
 *
 * <p>The PDFs (with screenshots, 1 to 4 MB each) are kept in their own <b>private</b> S3 bucket, not on this
 * server and not in the application bundle. A caller never receives the file from here: after
 * {@link ManualController} has checked that the caller may read that role's manual, this service returns a
 * short-lived pre-signed S3 URL, and the browser downloads the PDF straight from S3. The EC2 instance only signs
 * a URL (a local calculation) and, at most once an hour per file, asks S3 whether the file exists.
 *
 * <p>The feature is OFF while {@code app.manuals.pdf.bucket} is blank (local development, or before the bucket
 * is set up): {@link #link} then reports the PDF as unavailable and the screen simply hides the download
 * button. Credentials come from the default AWS chain (the EC2 instance role in production).
 */
@Service
public class ManualPdfService {

    private static final Logger log = LoggerFactory.getLogger(ManualPdfService.class);

    /** How long a "file exists" answer is trusted. A missing file is re-checked sooner. */
    private static final Duration FOUND_TTL = Duration.ofHours(1);
    private static final Duration MISSING_TTL = Duration.ofSeconds(60);

    /** What the screen needs to show and open a PDF. {@code url} is null when it is not available. */
    public record PdfLink(boolean available, String fileName, Long sizeBytes, String url, Instant expiresAt) {
        static PdfLink unavailable(String fileName) {
            return new PdfLink(false, fileName, null, null, null);
        }
    }

    private record Known(boolean exists, long size, Instant checkedAt) {
        boolean fresh(Instant now) {
            return checkedAt.plus(exists ? FOUND_TTL : MISSING_TTL).isAfter(now);
        }
    }

    private final String bucket;
    private final String prefix;
    private final Duration urlTtl;
    private final S3Client client;
    private final S3Presigner presigner;
    private final Map<String, Known> known = new ConcurrentHashMap<>();

    public ManualPdfService(
            @Value("${app.manuals.pdf.bucket:}") String bucket,
            @Value("${app.manuals.pdf.region:ap-south-1}") String region,
            @Value("${app.manuals.pdf.prefix:pdf/}") String prefix,
            @Value("${app.manuals.pdf.url-ttl:PT5M}") Duration urlTtl,
            @Value("${app.manuals.pdf.endpoint:}") String endpoint) {
        this.bucket = bucket == null ? "" : bucket.trim();
        this.prefix = normalisePrefix(prefix);
        this.urlTtl = urlTtl == null || urlTtl.isNegative() || urlTtl.isZero() ? Duration.ofMinutes(5) : urlTtl;
        if (this.bucket.isEmpty()) {
            this.client = null;
            this.presigner = null;
            log.info("Manual PDF downloads are off (app.manuals.pdf.bucket is blank).");
            return;
        }
        Region awsRegion = Region.of(region == null || region.isBlank() ? "ap-south-1" : region.trim());
        boolean customEndpoint = endpoint != null && !endpoint.isBlank();

        var clientBuilder = S3Client.builder()
                .region(awsRegion)
                .credentialsProvider(DefaultCredentialsProvider.create())
                .httpClientBuilder(ApacheHttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(3))
                        .socketTimeout(Duration.ofSeconds(5)))
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofSeconds(8))
                        .build());
        var presignerBuilder = S3Presigner.builder()
                .region(awsRegion)
                .credentialsProvider(DefaultCredentialsProvider.create());
        if (customEndpoint) {
            URI uri = URI.create(endpoint.trim());
            clientBuilder.endpointOverride(uri).forcePathStyle(true);
            presignerBuilder.endpointOverride(uri)
                    .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build());
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();
        log.info("Manual PDF downloads are on: s3://{}/{} (links valid {}).", this.bucket, this.prefix, this.urlTtl);
    }

    /** Whether a bucket is configured at all. */
    public boolean enabled() {
        return client != null;
    }

    /** The download name for a role's manual, e.g. {@code shifa-user-manual-pos-receptionist.pdf}. */
    public static String fileNameOf(String roleKey) {
        return "shifa-user-manual-" + roleKey + ".pdf";
    }

    /**
     * A signed link to the PDF of {@code roleKey} (already validated by the caller), or an "unavailable" answer
     * when the feature is off, the file is not in the bucket, or S3 cannot be reached. Never throws: a problem
     * with the bucket must not break the manual screen.
     */
    public PdfLink link(String roleKey) {
        String fileName = fileNameOf(roleKey);
        // The caller has already matched the key against the Role enum; this keeps the service safe on its own,
        // so nothing but a plain role key can ever become part of an S3 object key.
        if (!enabled() || roleKey == null || !roleKey.matches("[a-z]+(-[a-z]+)*")) {
            return PdfLink.unavailable(fileName);
        }
        String objectKey = prefix + fileName;
        Known state = lookup(objectKey);
        if (!state.exists()) {
            return PdfLink.unavailable(fileName);
        }
        try {
            GetObjectRequest get = GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey)
                    // Open it in the browser's PDF viewer (it has Download and Print), with a sensible file name.
                    .responseContentType("application/pdf")
                    .responseContentDisposition("inline; filename=\"" + fileName + "\"")
                    .responseCacheControl("private, max-age=86400")
                    .build();
            var presigned = presigner.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(urlTtl)
                    .getObjectRequest(get)
                    .build());
            return new PdfLink(true, fileName, state.size(), presigned.url().toString(), presigned.expiration());
        } catch (RuntimeException e) {
            log.warn("Could not sign a link for {}: {}", objectKey, e.toString());
            return PdfLink.unavailable(fileName);
        }
    }

    private Known lookup(String objectKey) {
        Instant now = Instant.now();
        Known cached = known.get(objectKey);
        if (cached != null && cached.fresh(now)) {
            return cached;
        }
        Known fresh;
        try {
            HeadObjectResponse head = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(objectKey).build());
            fresh = new Known(true, head.contentLength() == null ? 0L : head.contentLength(), now);
        } catch (S3Exception e) {
            // 404 = no such file; 403 = the role may not list the bucket, which S3 reports the same way for a missing key.
            if (e.statusCode() == 404 || e.statusCode() == 403) {
                log.debug("Manual PDF {} is not in s3://{} ({}).", objectKey, bucket, e.statusCode());
            } else {
                log.warn("Could not check manual PDF {} in s3://{}: {}", objectKey, bucket, e.getMessage());
            }
            fresh = new Known(false, 0L, now);
        } catch (RuntimeException e) {
            log.warn("Could not reach S3 to check manual PDF {}: {}", objectKey, e.toString());
            fresh = new Known(false, 0L, now);
        }
        known.put(objectKey, fresh);
        return fresh;
    }

    private static String normalisePrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return "";
        }
        String p = prefix.trim();
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        return p.isEmpty() || p.endsWith("/") ? p : p + "/";
    }

    @PreDestroy
    void close() {
        if (client != null) {
            client.close();
        }
        if (presigner != null) {
            presigner.close();
        }
    }
}
