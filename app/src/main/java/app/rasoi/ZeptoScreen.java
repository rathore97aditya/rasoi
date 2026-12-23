package app.rasoi;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import app.rasoi.core.Invoice;
import app.rasoi.core.Mcp;
import app.rasoi.core.ShopAuth;
import app.rasoi.core.Shopping;
import app.rasoi.core.Zepto;
import app.rasoi.core.ZeptoReport;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Past Zepto orders into At home. Sign-in happens on Zepto's own page in the browser; the browser
 * then comes back to a one-time address on this phone. The token stays in this phone's private
 * settings and is never synced or backed up.
 */
final class ZeptoScreen {
    private final MainActivity app;
    private final Ui ui;
    private final Handler handler = new Handler();

    /** The sign-in being waited for; closing it gives up. */
    private static ServerSocket waiting;

    ZeptoScreen(MainActivity app) {
        this.app = app;
        this.ui = app.ui;
    }

    private static SharedPreferences secrets(Context c) {
        return c.getSharedPreferences("secrets", Context.MODE_PRIVATE);
    }

    static boolean connected(Context c) {
        return !secrets(c).getString("zepto.access", "").isEmpty();
    }

    void open() {
        if (app.tour != null) {
            app.toast("Finish the tour first");
            return;
        }
        if (connected(app)) {
            orders();
            return;
        }
        new AlertDialog.Builder(app).setTitle("Connect Zepto")
                .setMessage("Zepto's own page opens in your browser and asks for your number and OTP. "
                        + "Rasoi never sees them. When it says you are signed in, come back here. If the page "
                        + "keeps loading, switch back to Rasoi.\n\n"
                        + "Rasoi can then read your past orders, and place an order as a trial: nothing is "
                        + "ordered until you tap Place order, and Rasoi cannot cancel one.\n\n"
                        + "A note on what Zepto sends back, with a few of your past items, goes to your sync "
                        + "sheet so problems can be fixed. Rasoi hides addresses and phone numbers first, as "
                        + "far as it can spot them.")
                .setPositiveButton("Sign in", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { signIn(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ---- signing in ----

    private void signIn() {
        giveUp();
        final AlertDialog wait = busy("Waiting for Zepto sign-in...", new Runnable() {
            public void run() {
                giveUp();
                SignInService.stop(app);
            }
        });
        new Thread(new Runnable() {
            public void run() {
                ServerSocket mine = null;
                String problem = null;
                try {
                    ShopAuth auth = new ShopAuth(Zepto.SERVER);
                    JSONObject meta = auth.discover();
                    mine = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
                    synchronized (ZeptoScreen.class) { waiting = mine; }
                    String redirect = ShopAuth.redirect(mine.getLocalPort());
                    String client = auth.register(meta, redirect);
                    String state = ShopAuth.random(), verifier = ShopAuth.random();
                    final Uri page = Uri.parse(auth.signInPage(meta, client, redirect, state, verifier));
                    final ServerSocket server = mine;
                    handler.post(new Runnable() {
                        public void run() {
                            // Cancelled in the meantime.
                            if (server.isClosed()) return;
                            // Started while Rasoi is still on screen, so that it stays awake behind
                            // the browser. It is only started once there is a page to wait for.
                            SignInService.start(app);
                            try {
                                app.startActivity(new Intent(Intent.ACTION_VIEW, page));
                            } catch (Exception e) {
                                app.toast("No browser to open Zepto's page with");
                                giveUp();
                                SignInService.stop(app);
                            }
                        }
                    });
                    String code = comeBack(mine, state);
                    String endpoint = meta.getString("token_endpoint");
                    keep(auth.exchange(endpoint, client, redirect, code, verifier), client, endpoint);
                } catch (Exception e) {
                    // A closed socket is the person pressing Cancel.
                    if (mine == null || !mine.isClosed()) problem = why(e);
                } finally {
                    close(mine);
                    // A newer sign-in keeps its own; only the last one standing stops the service.
                    synchronized (ZeptoScreen.class) {
                        if (waiting == mine) SignInService.stop(app);
                    }
                }
                final String failed = problem;
                handler.post(new Runnable() {
                    public void run() {
                        if (app.isFinishing() || app.isDestroyed()) return;
                        wait.dismiss();
                        if (failed != null) app.message("Zepto did not connect", failed);
                        else if (connected(app)) afterSignIn();
                    }
                });
            }
        }).start();
    }

    /** Waits for the browser to arrive with the code, and tells it to return to the app. */
    private static String comeBack(ServerSocket server, String state) throws IOException {
        server.setSoTimeout(600000);
        long end = System.currentTimeMillis() + 600000;
        while (System.currentTimeMillis() < end) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(5000);
                String line;
                try {
                    line = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8")).readLine();
                } catch (IOException e) {
                    continue;
                }
                if (line == null || !line.startsWith("GET /callback?")) continue;
                Uri u = Uri.parse("http://127.0.0.1" + line.split(" ")[1]);
                // Anything without our own state word is not the answer to this sign-in.
                if (!state.equals(u.getQueryParameter("state"))) continue;
                String code = u.getQueryParameter("code");
                String html = "<!doctype html><meta name=viewport content='width=device-width'>"
                        + "<body style='font:20px sans-serif;text-align:center;padding:40px'><p>"
                        + (code == null ? "Sign-in was not completed." : "Signed in.") + "</p>"
                        + "<a href='intent://signed-in#Intent;scheme=rasoi;package=app.rasoi;end'>Back to Rasoi</a>";
                byte[] body = html.getBytes("UTF-8");
                OutputStream out = s.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                        + body.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                out.write(body);
                out.flush();
                if (code == null) throw new IOException("Zepto's page did not finish the sign-in");
                return code;
            }
        }
        throw new IOException("The sign-in took too long");
    }

    private void keep(JSONObject tokens, String client, String endpoint) throws org.json.JSONException {
        SharedPreferences.Editor e = secrets(app).edit()
                .putString("zepto.access", tokens.getString("access_token"))
                .putString("zepto.client", client)
                .putString("zepto.endpoint", endpoint);
        if (tokens.has("refresh_token")) e.putString("zepto.refresh", tokens.getString("refresh_token"));
        e.apply();
    }

    private void forget() {
        secrets(app).edit().remove("zepto.access").remove("zepto.refresh").remove("zepto.client")
                .remove("zepto.endpoint").apply();
    }

    private static synchronized void giveUp() {
        close(waiting);
        waiting = null;
    }

    private static void close(ServerSocket s) {
        try {
            if (s != null) s.close();
        } catch (IOException ignored) {
            // Nothing to do about a socket that will not close.
        }
    }

    // ---- talking to Zepto ----

    interface Job<T> {
        T run(Mcp mcp, JSONArray tools) throws Exception;
    }

    interface Then<T> {
        void done(T result) throws Exception;
    }

    /** Runs a job off the screen thread, renewing the token once if Zepto says it has run out. */
    <T> void ask(String title, final Job<T> job, final Then<T> then) {
        final boolean[] dropped = {false};
        final AlertDialog wait = busy(title, new Runnable() {
            public void run() { dropped[0] = true; }
        });
        new Thread(new Runnable() {
            public void run() {
                T result = null;
                String problem = null;
                boolean signedOut = false;
                try {
                    try {
                        result = once(job);
                    } catch (Mcp.Refused e) {
                        if (e.code != 401) throw e;
                        renew();
                        result = once(job);
                    }
                } catch (Mcp.Refused e) {
                    signedOut = e.code == 401;
                    problem = why(e);
                } catch (Exception e) {
                    Log.w("Rasoi", "Zepto request failed", e);
                    problem = why(e);
                }
                final T found = result;
                final String failed = problem;
                final boolean out = signedOut;
                handler.post(new Runnable() {
                    public void run() {
                        if (dropped[0] || app.isFinishing() || app.isDestroyed()) return;
                        wait.dismiss();
                        if (out) {
                            forget();
                            app.message("Sign in to Zepto again", "Zepto ended the sign-in. Open Zepto orders "
                                    + "to connect again.");
                        } else if (failed != null) {
                            problem(failed);
                        } else {
                            try {
                                then.done(found);
                            } catch (Exception e) {
                                problem(why(e));
                            }
                        }
                    }
                });
            }
        }).start();
    }

    <T> T once(Job<T> job) throws Exception {
        Mcp mcp = new Mcp(Zepto.SERVER, secrets(app).getString("zepto.access", ""));
        mcp.start();
        return job.run(mcp, mcp.tools());
    }

    private void renew() throws Exception {
        SharedPreferences s = secrets(app);
        String refresh = s.getString("zepto.refresh", "");
        if (refresh.isEmpty()) throw new Mcp.Refused(401, "Signed out");
        try {
            keep(new ShopAuth(Zepto.SERVER).refresh(s.getString("zepto.endpoint", ""),
                    s.getString("zepto.client", ""), refresh), s.getString("zepto.client", ""),
                    s.getString("zepto.endpoint", ""));
        } catch (Mcp.Refused e) {
            // A refresh token the shop no longer takes means signing in again.
            throw e.code == 400 ? new Mcp.Refused(401, "Signed out") : e;
        }
    }

    // ---- orders ----

    private static final class Found {
        List<Zepto.Order> orders;
        String report;
    }

    /** Right after signing in: learn what Zepto offers, then show the orders. */
    private void afterSignIn() {
        ask("Reading your Zepto orders...", new Job<Found>() {
            public Found run(Mcp mcp, JSONArray tools) throws Exception {
                Found f = new Found();
                f.report = ZeptoReport.build(mcp, tools);
                try {
                    f.orders = Zepto.orders(mcp, tools);
                } catch (IOException e) {
                    Log.w("Rasoi", "No orders", e);
                }
                return f;
            }
        }, new Then<Found>() {
            public void done(Found f) throws Exception {
                ZeptoReport.save(app.store, f.report);
                app.changed();
                app.sync(false);
                list(f.orders);
            }
        });
    }

    private void orders() {
        ask("Reading your Zepto orders...", new Job<List<Zepto.Order>>() {
            public List<Zepto.Order> run(Mcp mcp, JSONArray tools) throws Exception {
                return Zepto.orders(mcp, tools);
            }
        }, new Then<List<Zepto.Order>>() {
            public void done(List<Zepto.Order> orders) { list(orders); }
        });
    }

    private void list(List<Zepto.Order> orders) {
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        final AlertDialog[] shown = new AlertDialog[1];
        if (orders == null || orders.isEmpty()) {
            body.addView(ui.text("Rasoi could not make out any orders in Zepto's answer. If your app has "
                    + "orders, tell Claude: the note on your sync sheet shows what Zepto sent.", 14, Ui.MUTED));
        } else {
            body.addView(ui.text("Pick an order to add to At home.", 13, Ui.MUTED));
            for (final Zepto.Order o : orders) {
                body.addView(ui.option(o.label, Zepto.imported(app.store, o.id) ? "Already added" : "",
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                shown[0].dismiss();
                                bring(o);
                            }
                        }));
            }
        }
        ScrollView scroll = new ScrollView(app);
        scroll.addView(body);
        shown[0] = new AlertDialog.Builder(app).setTitle("Zepto orders").setView(scroll)
                .setPositiveButton("Close", null)
                .setNeutralButton("Disconnect", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        forget();
                        app.toast("Zepto disconnected from this device");
                        app.redraw();
                    }
                }).show();
        app.redraw();
    }

    private void bring(final Zepto.Order order) {
        final List<String> known = Shopping.known(app.store);
        ask("Reading that order...", new Job<List<Invoice.Line>>() {
            public List<Invoice.Line> run(Mcp mcp, JSONArray tools) throws Exception {
                return Zepto.items(mcp, tools, order, known);
            }
        }, new Then<List<Invoice.Line>>() {
            public void done(List<Invoice.Line> lines) {
                if (lines.isEmpty()) {
                    app.message("Nothing to add", "Rasoi could not make out the items in that order. Tell "
                            + "Claude, or share its invoice PDF instead.");
                    return;
                }
                String note = (Zepto.imported(app.store, order.id) ? "You added this order before. " : "")
                        + order.label + ". Untick or correct anything that is wrong.";
                app.scan.show(lines, note, new Runnable() {
                    public void run() {
                        try {
                            Zepto.markImported(app.store, order.id);
                        } catch (org.json.JSONException e) {
                            throw new IllegalStateException(e);
                        }
                        app.changed();
                    }
                });
            }
        });
    }

    // ---- small helpers ----

    private void problem(String why) {
        app.message("Zepto did not answer as expected", why
                + "\n\nYour data is unchanged. Sharing the invoice PDF to Rasoi still works.");
    }

    static String why(Exception e) {
        String m = e.getMessage();
        if (e instanceof java.net.UnknownHostException) return "No internet, or Zepto's server cannot be found.";
        return m == null || m.isEmpty() ? "Something went wrong (" + e.getClass().getSimpleName() + ")." : m;
    }

    private AlertDialog busy(String title, final Runnable cancel) {
        ProgressBar spinner = new ProgressBar(app);
        spinner.setPadding(0, ui.dp(16), 0, ui.dp(8));
        return new AlertDialog.Builder(app).setTitle(title).setView(spinner).setCancelable(false)
                .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { cancel.run(); }
                }).show();
    }
}
