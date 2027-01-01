import app.rasoi.core.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** The made-up data of Sample, as the watch would be told it. */
public class WristSample {
    public static void main(String[] args) throws Exception {
        Store store = new Store();
        store.load(new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8));
        String today = Dates.today();
        store.merge(new org.json.JSONArray().put(new org.json.JSONObject().put("id", "note:" + today + ":D")
                .put("type", "note").put("updatedAt", 2)
                .put("data", new org.json.JSONObject().put("text", "Less chilli tonight"))));
        Files.write(Paths.get(args[1]), Wrist.snapshot(store, today, 9).toString().getBytes(StandardCharsets.UTF_8));
    }
}
