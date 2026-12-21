package com.mrcaddlr.tvinstaller;

import android.system.ErrnoException;
import android.system.Os;

import com.flyfishxu.kadb.cert.KadbPrivateKeyStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** Persists the ADB host private key without relying on Okio's Kotlin-only Path extensions. */
final class FilePrivateKeyStore implements KadbPrivateKeyStore {
    private final File keyFile;

    FilePrivateKeyStore(File keyFile) {
        this.keyFile = keyFile;
    }

    @Override
    public synchronized byte[] readPrivateKeyPem() {
        if (!keyFile.isFile()) return null;
        try (FileInputStream input = new FileInputStream(keyFile);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        } catch (IOException error) {
            throw new IllegalStateException("Unable to read the saved ADB identity", error);
        }
    }

    @Override
    public synchronized void writePrivateKeyPemAtomic(byte[] privateKeyPem) {
        File parent = keyFile.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            throw new IllegalStateException("Unable to create the ADB identity directory");
        }

        File temporary = null;
        try {
            temporary = File.createTempFile("adbkey-", ".tmp", parent);
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(privateKeyPem);
                output.flush();
                output.getFD().sync();
            }
            Os.rename(temporary.getAbsolutePath(), keyFile.getAbsolutePath());
        } catch (IOException | ErrnoException error) {
            if (temporary != null) temporary.delete();
            throw new IllegalStateException("Unable to save the ADB identity", error);
        }
    }

    @Override
    public synchronized void clear() {
        if (keyFile.exists() && !keyFile.delete()) {
            throw new IllegalStateException("Unable to clear the saved ADB identity");
        }
    }
}
