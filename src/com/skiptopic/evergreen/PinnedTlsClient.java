package com.skiptopic.evergreen;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Hashtable;
import java.util.Vector;

import org.spongycastle.crypto.tls.AlertDescription;
import org.spongycastle.crypto.tls.CertificateRequest;
import org.spongycastle.crypto.tls.CipherSuite;
import org.spongycastle.crypto.tls.DefaultTlsClient;
import org.spongycastle.crypto.tls.ExtensionType;
import org.spongycastle.crypto.tls.NameType;
import org.spongycastle.crypto.tls.ServerName;
import org.spongycastle.crypto.tls.ServerNameList;
import org.spongycastle.crypto.tls.TlsAuthentication;
import org.spongycastle.crypto.tls.TlsClientContext;
import org.spongycastle.crypto.tls.TlsCredentials;
import org.spongycastle.crypto.tls.TlsFatalAlert;

/**
 * Pure-Java TLS client (SpongyCastle lightweight stack, no system JSSE):
 *  - sends the TLS SNI (server_name) extension explicitly
 *  - offers ECDHE-ECDSA / ECDHE-RSA (AES-GCM, ChaCha20-Poly1305, AES-CBC)
 *    suites, plus RSA+AES-CBC as a legacy fallback
 *  - verifies the server chain against the pinned roots in RootCert
 * Works from Android 2.0.1 (API 6) up to 4.4+, where the system TLS stack
 * cannot be relied on (no SNI on <= 2.2, missing roots, quirks).
 */
class PinnedTlsClient extends DefaultTlsClient {
    private final String host;
    private final boolean insecure; // debug only (local mock server)
    private TlsClientContext context;
    String certInfo = "";
    String verifyError;

    PinnedTlsClient(String host, boolean insecure) {
        this.host = host;
        this.insecure = insecure;
    }

    public void init(TlsClientContext context) {
        super.init(context);
        this.context = context;
    }

    public int[] getCipherSuites() {
        return new int[] {
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
            CipherSuite.DRAFT_TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
            CipherSuite.DRAFT_TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA256,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA384,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA384,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA,
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_CBC_SHA,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA,
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA,
            CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA,
            CipherSuite.TLS_RSA_WITH_AES_256_CBC_SHA
        };
    }

    public Hashtable getClientExtensions() throws IOException {
        // super adds signature_algorithms plus (because getCipherSuites()
        // contains ECC suites) supported_groups and ec_point_formats.
        Hashtable ext = super.getClientExtensions();
        if (ext == null) ext = new Hashtable();
        Vector names = new Vector();
        names.addElement(new ServerName(NameType.host_name, host));
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        new ServerNameList(names).encode(bos);
        ext.put(Integer.valueOf(ExtensionType.server_name), bos.toByteArray());
        return ext;
    }

    public TlsAuthentication getAuthentication() throws IOException {
        return new TlsAuthentication() {
            public void notifyServerCertificate(org.spongycastle.crypto.tls.Certificate serverCertificate)
                    throws IOException {
                try {
                    org.spongycastle.asn1.x509.Certificate[] list = serverCertificate.getCertificateList();
                    if (list == null || list.length == 0) {
                        throw new TlsFatalAlert(AlertDescription.bad_certificate);
                    }
                    if (insecure) {
                        certInfo = "insecure-accepted(" + list.length + ")";
                        return;
                    }
                    CertificateFactory cf = CertificateFactory.getInstance("X.509");
                    X509Certificate[] chain = new X509Certificate[list.length];
                    for (int i = 0; i < list.length; i++) {
                        chain[i] = (X509Certificate) cf.generateCertificate(
                                new ByteArrayInputStream(list[i].getEncoded()));
                    }
                    certInfo = CertVerifier.summary(chain);
                    verifyError = CertVerifier.verifyChain(chain, host, CertVerifier.clockSane());
                    if (verifyError != null) {
                        throw new TlsFatalAlert(AlertDescription.bad_certificate);
                    }
                } catch (TlsFatalAlert e) {
                    throw e;
                } catch (Throwable t) {
                    verifyError = CertVerifier.describe(t);
                    throw new TlsFatalAlert(AlertDescription.bad_certificate, t);
                }
            }

            public TlsCredentials getClientCredentials(CertificateRequest certificateRequest)
                    throws IOException {
                return null;
            }
        };
    }
}
