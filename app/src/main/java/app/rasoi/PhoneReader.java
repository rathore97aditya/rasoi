package app.rasoi;

import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Rect;
import app.rasoi.core.Shopping;
import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the text in pictures on the phone itself, with Google's ML Kit. The pictures are not sent
 * anywhere; the library does report usage and diagnostic figures to Google.
 */
final class PhoneReader {
    private PhoneReader() { }

    interface Done {
        void read(List<List<String>> rowsPerPicture);
        void failed(String why);
    }

    static void read(List<Bitmap> pictures, Done done) {
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        next(recognizer, pictures, new ArrayList<List<String>>(), done);
    }

    /** One picture at a time; ML Kit answers on the main thread. */
    private static void next(final TextRecognizer recognizer, final List<Bitmap> pictures,
                             final List<List<String>> out, final Done done) {
        if (out.size() == pictures.size()) {
            recognizer.close();
            done.read(out);
            return;
        }
        recognizer.process(InputImage.fromBitmap(pictures.get(out.size()), 0))
                .addOnSuccessListener(new OnSuccessListener<Text>() {
                    @Override
                    public void onSuccess(Text text) {
                        List<Shopping.Box> boxes = new ArrayList<Shopping.Box>();
                        for (Text.TextBlock block : text.getTextBlocks()) {
                            for (Text.Line line : block.getLines()) {
                                // The corners give the line's tilt, which the upright box hides.
                                Point[] c = line.getCornerPoints();
                                if (c != null && c.length == 4 && c[1].x > c[0].x) {
                                    boxes.add(new Shopping.Box(line.getText(), c[0].x, c[0].y, c[3].y,
                                            (c[1].y - c[0].y) / (double) (c[1].x - c[0].x)));
                                    continue;
                                }
                                Rect r = line.getBoundingBox();
                                if (r != null) boxes.add(new Shopping.Box(line.getText(), r.left, r.top, r.bottom));
                            }
                        }
                        out.add(Shopping.rows(boxes));
                        next(recognizer, pictures, out, done);
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(Exception e) {
                        recognizer.close();
                        done.failed(String.valueOf(e.getMessage()));
                    }
                });
    }
}
