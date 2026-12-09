package com.domenota.arcanum.pdf;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.io.File;
import java.io.IOException;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35})
public class PdfObjectWriterTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Context context = ApplicationProvider.getApplicationContext();

    private File fixture(String name, boolean annotation, String... words) throws IOException {
        PDFBoxResourceLoader.init(context);
        File file = folder.newFile(name);
        try (PDDocument doc = new PDDocument()) {
            for (String word : words) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                    stream.beginText();
                    stream.setFont(PDType1Font.HELVETICA, 18);
                    stream.newLineAtOffset(40, 100);
                    stream.showText(word);
                    stream.endText();
                }
                if (annotation) page.getAnnotations().add(new PDAnnotationText());
            }
            doc.save(file);
        }
        return file;
    }

    @Test public void actualPageObjectsAreReorderedAndMergedWithoutLosingText() throws IOException {
        File a = fixture("a.pdf", false, "FIRST", "SECOND", "THIRD");
        File b = fixture("b.pdf", false, "FOURTH");
        File out = folder.newFile("out.pdf");
        byte[] before = java.nio.file.Files.readAllBytes(a.toPath());
        PdfObjectWriter.write(context, new File[]{a,b}, new int[]{3,1},
            new int[]{0,1,0}, new int[]{2,0,0}, out, () -> {});
        try (PDDocument saved = PDDocument.load(out)) {
            assertEquals(3, saved.getNumberOfPages());
            String text = new PDFTextStripper().getText(saved);
            assertTrue(text.indexOf("THIRD") >= 0);
            assertTrue(text.indexOf("FOURTH") > text.indexOf("THIRD"));
            assertTrue(text.indexOf("FIRST") > text.indexOf("FOURTH"));
            assertFalse(text.contains("SECOND"));
        }
        assertArrayEquals(before, java.nio.file.Files.readAllBytes(a.toPath()));
    }

    @Test public void unsupportedAnnotationAndStaleCountNeverWriteCandidate() throws IOException {
        File source = fixture("annotated.pdf", true, "KEEP");
        File out = folder.newFile("refuse.pdf");
        for (int count : new int[]{1,2}) {
            try {
                PdfObjectWriter.write(context, new File[]{source}, new int[]{count},
                    new int[]{0}, new int[]{0}, out, () -> {});
                fail("Unsupported document must not be written");
            } catch (IOException expected) {
                assertEquals(0, out.length());
            }
        }
    }
}
