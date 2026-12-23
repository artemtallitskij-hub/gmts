package com.gamemaker.ts;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Project Manager: проект хранится на устройстве как обычная папка. */
final class Project {
    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    static void unzip(InputStream src, File dir) throws IOException {
        String root = dir.getCanonicalPath() + File.separator;
        int count = 0;
        try (ZipInputStream z = new ZipInputStream(src)) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; count++) {
                File f = new File(dir, e.getName());
                if (!f.getCanonicalPath().startsWith(root)) throw new IOException("Опасный путь: " + e.getName());
                File folder = e.isDirectory() ? f : f.getParentFile();
                if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Не создана папка " + folder.getName());
                if (!e.isDirectory()) try (OutputStream out = new FileOutputStream(f)) { copy(z, out); }
            }
        }
        if (count == 0) throw new IOException("Это не ZIP или архив пуст");
    }

    static void zip(File dir, String prefix, ZipOutputStream z) throws IOException {
        File[] all = dir.listFiles();
        if (all == null) throw new IOException("Нет доступа к " + dir.getName());
        for (File f : all) {
            String name = prefix + f.getName();
            z.putNextEntry(new ZipEntry(f.isDirectory() ? name + "/" : name));
            if (f.isDirectory()) { z.closeEntry(); zip(f, name + "/", z); }
            else { try (InputStream in = new FileInputStream(f)) { copy(in, z); } z.closeEntry(); }
        }
    }

    static void list(File dir, String prefix, List<String> out) {
        File[] all = dir.listFiles();
        if (all == null) return;
        Arrays.sort(all);
        for (File f : all) {
            if (f.isDirectory()) list(f, prefix + f.getName() + "/", out);
            else out.add(prefix + f.getName());
        }
    }

    static byte[] read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            return out.toByteArray();
        }
    }

    /** Сначала пишем во временный файл, чтобы не испортить оригинал при сбое. */
    static void write(File f, byte[] data, File tmpDir) throws IOException {
        File tmp = new File(tmpDir, "save.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); out.getFD().sync(); }
        if (!tmp.renameTo(f)) throw new IOException("Не удалось сохранить " + f.getName());
    }

    static void delete(File f) {
        File[] all = f.listFiles();
        if (all != null) for (File c : all) delete(c);
        f.delete();
    }
}
