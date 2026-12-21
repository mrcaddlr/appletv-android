package com.mrcaddlr.tvinstaller;

import android.content.Context;
import android.os.Build;
import android.util.Base64;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Date;
import java.util.Random;

import android.sun.security.x509.AlgorithmId;
import android.sun.security.x509.CertificateAlgorithmId;
import android.sun.security.x509.CertificateExtensions;
import android.sun.security.x509.CertificateIssuerName;
import android.sun.security.x509.CertificateSerialNumber;
import android.sun.security.x509.CertificateSubjectName;
import android.sun.security.x509.CertificateValidity;
import android.sun.security.x509.CertificateVersion;
import android.sun.security.x509.CertificateX509Key;
import android.sun.security.x509.KeyIdentifier;
import android.sun.security.x509.PrivateKeyUsageExtension;
import android.sun.security.x509.SubjectKeyIdentifierExtension;
import android.sun.security.x509.X500Name;
import android.sun.security.x509.X509CertImpl;
import android.sun.security.x509.X509CertInfo;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;

public final class AdbConnectionManager extends AbsAdbConnectionManager {
    private static AdbConnectionManager instance;
    private final PrivateKey privateKey;
    private final Certificate certificate;

    public static synchronized AdbConnectionManager get(Context context) throws Exception {
        if (instance == null) instance = new AdbConnectionManager(context.getApplicationContext());
        return instance;
    }

    /**
     * Discard the entire ADB transport and its worker threads after a dead stream.
     * A fresh manager reuses the persisted key pair, so the TV does not need to be
     * authorized again.
     */
    public static synchronized AdbConnectionManager reset(Context context) throws Exception {
        AdbConnectionManager previous = instance;
        instance = null;
        if (previous != null) {
            try {
                previous.disconnect();
            } catch (Exception ignored) {
                // The old socket may already have died. Continue with a clean manager.
            }
        }
        return get(context.getApplicationContext());
    }

    private AdbConnectionManager(Context context) throws Exception {
        setApi(Build.VERSION.SDK_INT);
        File keyFile = new File(context.getFilesDir(), "adb-private-key.der");
        File certFile = new File(context.getFilesDir(), "adb-certificate.pem");
        if (keyFile.exists() && certFile.exists()) {
            byte[] keyBytes = readAll(keyFile);
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
            try (InputStream input = new FileInputStream(certFile)) {
                certificate = CertificateFactory.getInstance("X.509").generateCertificate(input);
            }
        } else {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048, SecureRandom.getInstance("SHA1PRNG"));
            KeyPair pair = generator.generateKeyPair();
            privateKey = pair.getPrivate();
            PublicKey publicKey = pair.getPublic();
            String algorithm = "SHA512withRSA";
            Date start = new Date();
            Date end = new Date(System.currentTimeMillis() + 3650L * 24 * 60 * 60 * 1000);
            CertificateExtensions extensions = new CertificateExtensions();
            extensions.set("SubjectKeyIdentifier",
                    new SubjectKeyIdentifierExtension(new KeyIdentifier(publicKey).getIdentifier()));
            extensions.set("PrivateKeyUsage", new PrivateKeyUsageExtension(start, end));
            X500Name name = new X500Name("CN=TV Installer");
            CertificateValidity validity = new CertificateValidity(start, end);
            X509CertInfo info = new X509CertInfo();
            info.set("version", new CertificateVersion(2));
            info.set("serialNumber", new CertificateSerialNumber(new Random().nextInt() & Integer.MAX_VALUE));
            info.set("algorithmID", new CertificateAlgorithmId(AlgorithmId.get(algorithm)));
            info.set("subject", new CertificateSubjectName(name));
            info.set("key", new CertificateX509Key(publicKey));
            info.set("validity", validity);
            info.set("issuer", new CertificateIssuerName(name));
            info.set("extensions", extensions);
            X509CertImpl cert = new X509CertImpl(info);
            cert.sign(privateKey, algorithm);
            certificate = cert;
            try (FileOutputStream output = new FileOutputStream(keyFile)) {
                output.write(privateKey.getEncoded());
            }
            String pem = "-----BEGIN CERTIFICATE-----\n"
                    + Base64.encodeToString(certificate.getEncoded(), Base64.NO_WRAP)
                    + "\n-----END CERTIFICATE-----\n";
            try (FileOutputStream output = new FileOutputStream(certFile)) {
                output.write(pem.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream input = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int offset = 0;
            while (offset < data.length) {
                int count = input.read(data, offset, data.length - offset);
                if (count < 0) break;
                offset += count;
            }
            if (offset != data.length) throw new IOException("Incomplete ADB key file");
            return data;
        }
    }

    @Override protected PrivateKey getPrivateKey() { return privateKey; }
    @Override protected Certificate getCertificate() { return certificate; }
    @Override protected String getDeviceName() { return "TV Installer"; }
}
