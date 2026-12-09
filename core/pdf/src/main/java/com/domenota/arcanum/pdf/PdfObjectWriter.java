package com.domenota.arcanum.pdf;

import android.content.Context;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.cos.COSBase;
import com.tom_roush.pdfbox.cos.COSDictionary;
import com.tom_roush.pdfbox.cos.COSName;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.multipdf.PDFCloneUtility;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Candidate object writer. The caller must pass only verified private snapshots
 * and a reserved empty candidate in the same workspace. Never receives a live
 * catalog file. No form, encryption, action, attachment or outline conversion.
 * No document rasterization. Independent PDFium validation is mandatory.
 * The application coordinator owns the journaled save/copy boundary; this
 * writer alone must never replace a catalog-owned file.
 */
public final class PdfObjectWriter {
    private PdfObjectWriter() {}
    private static final long TOTAL_SCRATCH = 1024L * 1024 * 1024;
    private static final long MAX_INPUT = 512L * 1024 * 1024;
    private static final int MAX_PAGES = 20_000;
    private static final Set<String> ROOT_KEYS = set("Type", "Pages", "Version", "Lang",
        "Metadata", "ViewerPreferences", "PageLayout", "PageMode");
    private static final Set<String> PAGE_KEYS = set("Type", "Parent", "Resources", "MediaBox",
        "CropBox", "BleedBox", "TrimBox", "ArtBox", "Rotate", "Contents", "Group", "UserUnit");

    public static void write(Context context, File[] sources, int[] expectedCounts,
        int[] sourceIndices, int[] pageIndices, File output, Runnable checkAccess) throws IOException {
        checkAccess.run();
        if (sources.length == 0 || sources.length > 16 || expectedCounts.length != sources.length
            || sourceIndices.length == 0 || sourceIndices.length > MAX_PAGES
            || sourceIndices.length != pageIndices.length) throw new IOException("PDF_EDIT_PLAN");
        File directory = output.getAbsoluteFile().getParentFile();
        if (directory == null || !directory.equals(directory.getCanonicalFile())
            || !Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)
            || !regular(output, directory) || output.length() != 0)
            throw new IOException("PDF_EDIT_OUTPUT_PATH");
        Set<File> distinct = new HashSet<>();
        long bytes = 0;
        for (int i = 0; i < sources.length; i++) {
            File source = sources[i];
            if (!regular(source, directory) || source.equals(output) || !distinct.add(source)
                || expectedCounts[i] < 1 || expectedCounts[i] > MAX_PAGES)
                throw new IOException("PDF_EDIT_SOURCE_PATH");
            bytes = Math.addExact(bytes, source.length());
            if (source.length() <= 0 || bytes > MAX_INPUT) throw new IOException("PDF_EDIT_SOURCE_LIMIT");
        }
        Set<Long> selected = new HashSet<>();
        for (int i = 0; i < sourceIndices.length; i++) {
            int source = sourceIndices[i], page = pageIndices[i];
            if (source < 0 || source >= sources.length || page < 0 || page >= expectedCounts[source]
                || !selected.add((((long)source) << 32) | (page & 0xffffffffL)))
                throw new IOException("PDF_EDIT_PAGE_PLAN");
        }
        PDFBoxResourceLoader.init(context.getApplicationContext());
        long scratchLimit = TOTAL_SCRATCH / (sources.length + 1L);
        List<PDDocument> opened = new ArrayList<>();
        try (PDDocument result = new PDDocument(memory(directory, scratchLimit))) {
            float version = 1.4f;
            for (int i = 0; i < sources.length; i++) {
                checkAccess.run();
                PDDocument source = PDDocument.load(sources[i], memory(directory, scratchLimit));
                opened.add(source);
                preflight(source, expectedCounts[i], sources.length > 1, checkAccess);
                version = Math.max(version, source.getVersion());
            }
            result.setVersion(version);
            List<PDFCloneUtility> cloners = new ArrayList<>();
            for (int i = 0; i < sources.length; i++) cloners.add(new PDFCloneUtility(result));
            int primaryIndex = sourceIndices[0];
            PDDocument primary = opened.get(primaryIndex);
            PDFCloneUtility primaryCloner = cloners.get(primaryIndex);
            COSDictionary information = (COSDictionary) primaryCloner.cloneForNewDocument(
                primary.getDocumentInformation().getCOSObject());
            result.setDocumentInformation(new PDDocumentInformation(information));
            if (sources.length == 1) {
                COSDictionary oldRoot = primary.getDocumentCatalog().getCOSObject();
                COSDictionary newRoot = result.getDocumentCatalog().getCOSObject();
                for (String key : ROOT_KEYS) {
                    if ("Type".equals(key) || "Pages".equals(key) || "Version".equals(key)) continue;
                    COSName name = COSName.getPDFName(key);
                    COSBase value = oldRoot.getItem(name);
                    if (value != null) newRoot.setItem(name, primaryCloner.cloneForNewDocument(value));
                }
            }
            for (int i = 0; i < sourceIndices.length; i++) {
                checkAccess.run();
                int index = sourceIndices[i];
                PDPage page = opened.get(index).getPage(pageIndices[i]);
                // Resolve inheritable values before detaching the page. Copy page
                // objects and raw content streams, never the source page tree.
                COSDictionary isolated = new COSDictionary(page.getCOSObject());
                isolated.removeItem(COSName.PARENT);
                isolated.setItem(COSName.MEDIA_BOX, page.getMediaBox());
                isolated.setItem(COSName.CROP_BOX, page.getCropBox());
                isolated.setInt(COSName.ROTATE, page.getRotation());
                if (page.getResources() != null) isolated.setItem(COSName.RESOURCES, page.getResources());
                COSDictionary copied = (COSDictionary) cloners.get(index).cloneForNewDocument(isolated);
                result.addPage(new PDPage(copied));
            }
            checkAccess.run();
            if (!regular(output, directory) || output.length() != 0)
                throw new IOException("PDF_EDIT_OUTPUT_CONFLICT");
            result.save(output);
            checkAccess.run();
        } finally {
            IOException failed = null;
            for (PDDocument source : opened) {
                try { source.close(); }
                catch (IOException error) { if (failed == null) failed = error; else failed.addSuppressed(error); }
            }
            if (failed != null) throw failed;
        }
    }

    private static MemoryUsageSetting memory(File directory, long limit) {
        return MemoryUsageSetting.setupTempFileOnly(limit).setTempDir(directory);
    }

    private static void preflight(PDDocument source, int expectedCount, boolean merge,
                                  Runnable checkAccess) throws IOException {
        if (source.isEncrypted() || source.getNumberOfPages() != expectedCount)
            throw new IOException("PDF_EDIT_ENCRYPTED_OR_SOURCE_COUNT");
        COSDictionary root = source.getDocumentCatalog().getCOSObject();
        requireKeys(root, merge ? set("Type", "Pages", "Version") : ROOT_KEYS);
        if (!source.getSignatureDictionaries().isEmpty()) throw new IOException("PDF_EDIT_SIGNED");
        for (PDPage page : source.getPages()) {
            checkAccess.run();
            // The allowlist rejects annotations, page actions, tagged structure
            // and page-level metadata rather than dropping or silently flattening them.
            requireKeys(page.getCOSObject(), PAGE_KEYS);
            if (page.getMediaBox().getWidth() <= 0 || page.getMediaBox().getHeight() <= 0
                || page.getCropBox().getWidth() <= 0 || page.getCropBox().getHeight() <= 0)
                throw new IOException("PDF_EDIT_PAGE_GEOMETRY");
        }
    }

    private static void requireKeys(COSDictionary dictionary, Set<String> allowed) throws IOException {
        for (COSName key : dictionary.keySet()) {
            if (!allowed.contains(key.getName())) throw new IOException("PDF_EDIT_UNSUPPORTED_STRUCTURE");
        }
    }

    private static boolean regular(File file, File directory) throws IOException {
        return file.equals(file.getAbsoluteFile()) && file.equals(file.getCanonicalFile())
            && directory.equals(file.getParentFile())
            && Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    private static Set<String> set(String... values) {
        Set<String> result = new HashSet<>();
        java.util.Collections.addAll(result, values);
        return result;
    }
}
