package com.skiptopic.evergreen;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.security.PublicKey;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

import javax.security.auth.x500.X500Principal;

import org.spongycastle.asn1.ASN1Encoding;
import org.spongycastle.asn1.ASN1Integer;
import org.spongycastle.asn1.ASN1Sequence;
import org.spongycastle.asn1.x509.SubjectPublicKeyInfo;
import org.spongycastle.crypto.Digest;
import org.spongycastle.crypto.digests.SHA1Digest;
import org.spongycastle.crypto.digests.SHA224Digest;
import org.spongycastle.crypto.digests.SHA256Digest;
import org.spongycastle.crypto.digests.SHA384Digest;
import org.spongycastle.crypto.digests.SHA512Digest;
import org.spongycastle.crypto.params.AsymmetricKeyParameter;
import org.spongycastle.crypto.params.ECPublicKeyParameters;
import org.spongycastle.crypto.params.RSAKeyParameters;
import org.spongycastle.crypto.signers.ECDSASigner;
import org.spongycastle.crypto.signers.RSADigestSigner;
import org.spongycastle.crypto.util.PublicKeyFactory;

/**
 * Certificate chain check for the pinned API endpoints: validity dates (when
 * the device clock looks sane), signatures leaf -> intermediate(s) -> one of
 * the pinned roots (RootCert.ALL) and host name. Only old Java APIs are used.
 *
 * Some servers send a cross-signed version of a pinned root (same subject and
 * public key, but issued by an older public root), e.g. GlobalSign Root R46
 * cross-signed by GlobalSign Root R3 or GTS Root R4 cross-signed by GlobalSign
 * Root CA. Such a certificate is accepted as the trust anchor because it
 * carries exactly the pinned root's subject and public key.
 */
class CertVerifier {
    private static X509Certificate[] roots;

    private CertVerifier() {}

    /** false when the device clock is before 2024 (fresh emulators boot at 1970). */
    static boolean clockSane() {
        return System.currentTimeMillis() > 1704067200000L;
    }

    static synchronized X509Certificate[] getRoots() throws Exception {
        if (roots == null) {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            String[] pems = RootCert.ALL;
            X509Certificate[] arr = new X509Certificate[pems.length];
            for (int i = 0; i < pems.length; i++) {
                arr[i] = (X509Certificate) cf.generateCertificate(
                        new ByteArrayInputStream(pems[i].getBytes("ASCII")));
            }
            roots = arr;
        }
        return roots;
    }

    /** Original single-root accessor (DigiCert Global Root G2). */
    static synchronized X509Certificate getRoot() throws Exception {
        return getRoots()[0];
    }

    /** Returns null when the chain is trusted, otherwise a short reason. */
    static String verifyChain(X509Certificate[] chain, String host, boolean checkDates) {
        try {
            if (chain == null || chain.length == 0) return "empty chain";
            if (checkDates) {
                for (int i = 0; i < chain.length; i++) {
                    chain[i].checkValidity();
                }
            }
            X509Certificate[] pinned = getRoots();
            X509Certificate last = chain[chain.length - 1];

            // Find a trust anchor somewhere in the supplied chain (normally the
            // last certificate; tolerate extra certificates served after it).
            int anchorIdx = -1;
            for (int i = 0; i < chain.length && anchorIdx < 0; i++) {
                for (int j = 0; j < pinned.length; j++) {
                    if (isAnchor(chain[i], pinned[j])) {
                        anchorIdx = i;
                        break;
                    }
                }
            }
            // The server may omit the root: then the last certificate must be
            // signed directly by one of the pinned roots.
            if (anchorIdx < 0) {
                for (int j = 0; j < pinned.length; j++) {
                    try {
                        verifySignedBy(last, pinned[j]);
                        anchorIdx = chain.length - 1;
                        break;
                    } catch (Throwable ignore) {
                    }
                }
            }
            if (anchorIdx < 0) {
                return "untrusted root: " + shortName(last.getIssuerDN().getName())
                        + " (chain: " + summary(chain) + ")";
            }
            for (int i = 0; i < anchorIdx; i++) {
                verifySignedBy(chain[i], chain[i + 1]);
            }
            return checkHostname(chain[0], host);
        } catch (Throwable t) {
            return describe(t);
        }
    }

    /** True if cert is the pinned root itself or a cross-signed copy of it. */
    private static boolean isAnchor(X509Certificate cert, X509Certificate pinned) {
        try {
            if (bytesEqual(cert.getEncoded(), pinned.getEncoded())) return true;
        } catch (Throwable ignore) {
        }
        try {
            X500Principal a = cert.getSubjectX500Principal();
            X500Principal b = pinned.getSubjectX500Principal();
            if (a == null || b == null || !a.equals(b)) return false;
            PublicKey ka = cert.getPublicKey();
            PublicKey kb = pinned.getPublicKey();
            if (ka == null || kb == null) return false;
            return bytesEqual(ka.getEncoded(), kb.getEncoded());
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Verify cert's signature with issuer's public key. Old Android JCA
     * providers cannot verify ECDSA certificate signatures (e.g. Android 2.3
     * throws NoSuchAlgorithmException for OID 1.2.840.10045.4.3.2), so fall
     * back to SpongyCastle's pure-Java signers on any JCA failure.
     */
    private static void verifySignedBy(X509Certificate cert, X509Certificate issuer) throws Exception {
        try {
            cert.verify(issuer.getPublicKey());
            return;
        } catch (Throwable jca) {
            if (verifyLightweight(cert, issuer)) return;
            throw new CertificateException("signature check failed: " + describe(jca));
        }
    }

    static boolean verifyLightweight(X509Certificate cert, X509Certificate issuer) {
        try {
            org.spongycastle.asn1.x509.Certificate c =
                    org.spongycastle.asn1.x509.Certificate.getInstance(cert.getEncoded());
            org.spongycastle.asn1.x509.Certificate ic =
                    org.spongycastle.asn1.x509.Certificate.getInstance(issuer.getEncoded());
            byte[] tbs = c.getTBSCertificate().getEncoded(ASN1Encoding.DER);
            byte[] sig = c.getSignature().getBytes();
            String oid = c.getSignatureAlgorithm().getAlgorithm().getId();
            SubjectPublicKeyInfo spki = ic.getSubjectPublicKeyInfo();
            AsymmetricKeyParameter pub = PublicKeyFactory.createKey(spki);

            if (pub instanceof ECPublicKeyParameters) {
                Digest digest = ecdsaDigest(oid);
                if (digest == null) return false;
                digest.update(tbs, 0, tbs.length);
                byte[] hash = new byte[digest.getDigestSize()];
                digest.doFinal(hash, 0);
                ASN1Sequence seq = ASN1Sequence.getInstance(sig);
                BigInteger r = ASN1Integer.getInstance(seq.getObjectAt(0)).getValue();
                BigInteger s = ASN1Integer.getInstance(seq.getObjectAt(1)).getValue();
                ECDSASigner signer = new ECDSASigner();
                signer.init(false, pub);
                return signer.verifySignature(hash, r, s);
            }
            if (pub instanceof RSAKeyParameters) {
                Digest digest = rsaDigest(oid);
                if (digest == null) return false;
                RSADigestSigner signer = new RSADigestSigner(digest);
                signer.init(false, pub);
                signer.update(tbs, 0, tbs.length);
                return signer.verifySignature(sig);
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Digest ecdsaDigest(String oid) {
        if ("1.2.840.10045.4.1".equals(oid)) return new SHA1Digest();
        if ("1.2.840.10045.4.3.1".equals(oid)) return new SHA224Digest();
        if ("1.2.840.10045.4.3.2".equals(oid)) return new SHA256Digest();
        if ("1.2.840.10045.4.3.3".equals(oid)) return new SHA384Digest();
        if ("1.2.840.10045.4.3.4".equals(oid)) return new SHA512Digest();
        return null;
    }

    private static Digest rsaDigest(String oid) {
        if ("1.2.840.113549.1.1.5".equals(oid)) return new SHA1Digest();
        if ("1.2.840.113549.1.1.14".equals(oid)) return new SHA224Digest();
        if ("1.2.840.113549.1.1.11".equals(oid)) return new SHA256Digest();
        if ("1.2.840.113549.1.1.12".equals(oid)) return new SHA384Digest();
        if ("1.2.840.113549.1.1.13".equals(oid)) return new SHA512Digest();
        return null;
    }

    static String summary(X509Certificate[] chain) {
        if (chain == null || chain.length == 0) return "no certs";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < chain.length; i++) {
            if (i > 0) sb.append(" -> ");
            try {
                sb.append(shortName(chain[i].getSubjectDN().getName()));
            } catch (Throwable t) {
                sb.append("?");
            }
        }
        return sb.toString();
    }

    private static String shortName(String dn) {
        if (dn == null) return "?";
        int idx = dn.indexOf("CN=");
        if (idx >= 0) {
            String s = dn.substring(idx + 3);
            int comma = s.indexOf(',');
            if (comma > 0) s = s.substring(0, comma);
            return s;
        }
        return dn.length() > 40 ? dn.substring(0, 40) : dn;
    }

    private static String checkHostname(X509Certificate leaf, String host) {
        try {
            Collection san = leaf.getSubjectAlternativeNames();
            if (san != null) {
                Iterator it = san.iterator();
                while (it.hasNext()) {
                    Object o = it.next();
                    if (!(o instanceof List)) continue;
                    List entry = (List) o;
                    if (entry.size() < 2) continue;
                    Object t = entry.get(0);
                    Object v = entry.get(1);
                    if (t instanceof Integer && ((Integer) t).intValue() == 2 && v instanceof String) {
                        if (matchHost((String) v, host)) return null;
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        String dn = null;
        try {
            dn = leaf.getSubjectDN().getName();
        } catch (Throwable ignore) {
        }
        if (dn != null) {
            int idx = dn.indexOf("CN=");
            if (idx >= 0) {
                String cn = dn.substring(idx + 3);
                int comma = cn.indexOf(',');
                if (comma > 0) cn = cn.substring(0, comma);
                if (matchHost(cn, host)) return null;
            }
        }
        return "hostname mismatch: want " + host + ", cert=" + dn;
    }

    private static boolean matchHost(String pattern, String host) {
        if (pattern == null || host == null) return false;
        pattern = pattern.toLowerCase();
        host = host.toLowerCase();
        if (pattern.equals(host)) return true;
        if (pattern.startsWith("*.")) {
            String suffix = pattern.substring(1); // ".example.com"
            return host.endsWith(suffix)
                    && host.indexOf('.') == host.length() - suffix.length();
        }
        return false;
    }

    static boolean bytesEqual(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) return false;
        }
        return true;
    }

    static String describe(Throwable t) {
        StringBuffer sb = new StringBuffer();
        int depth = 0;
        while (t != null && depth < 5) {
            if (depth > 0) sb.append(" <- ");
            sb.append(t.getClass().getName());
            String m = t.getMessage();
            if (m != null) sb.append(": ").append(m.replace('\n', ' ').replace('\r', ' '));
            t = t.getCause();
            depth++;
        }
        return sb.toString();
    }
}
