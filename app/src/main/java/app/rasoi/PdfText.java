package app.rasoi;

import android.content.Context;
import app.rasoi.core.Invoice;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The words a PDF holds and where they sit. This reads the file's own text; no picture is taken. */
final class PdfText {
    private static final int MAX_PAGES = 30;

    private PdfText() { }

    static List<Invoice.Word> words(Context context, File pdf) throws IOException {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try (PDDocument document = PDDocument.load(pdf)) {
            Collector collector = new Collector();
            collector.setSortByPosition(true);
            collector.setEndPage(MAX_PAGES);
            collector.getText(document);
            return collector.words;
        }
    }

    private static final class Collector extends PDFTextStripper {
        final List<Invoice.Word> words = new ArrayList<Invoice.Word>();

        Collector() throws IOException { }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            // A run can hold several columns' worth of words, so it is split at its spaces.
            StringBuilder word = new StringBuilder();
            float x0 = 0, x1 = 0, y = 0;
            for (TextPosition p : positions) {
                String c = p.getUnicode();
                if (c == null || c.trim().isEmpty()) {
                    add(word, x0, x1, y);
                    continue;
                }
                if (word.length() > 0 && p.getXDirAdj() - x1 > 3) add(word, x0, x1, y);
                if (word.length() == 0) {
                    x0 = p.getXDirAdj();
                    y = p.getYDirAdj();
                }
                word.append(c);
                x1 = p.getXDirAdj() + p.getWidthDirAdj();
            }
            add(word, x0, x1, y);
        }

        private void add(StringBuilder word, float x0, float x1, float y) {
            if (word.length() == 0) return;
            words.add(new Invoice.Word(getCurrentPageNo(), x0, x1, y, word.toString()));
            word.setLength(0);
        }
    }
}
