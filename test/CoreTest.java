import java.util.ArrayList;
import java.util.Arrays;
import app.rasoi.core.*;
import java.util.List;

/** Plain-Java tests for the logic; no Android needed. */
public class CoreTest {
    static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    static GroceryPlanner.Line line(Store s, String week, String key) {
        for (GroceryPlanner.Line l : GroceryPlanner.build(s, week)) if (l.key.equals(key)) return l;
        return null;
    }

    static void plan(Store s, String date, String meal, String recipe, int servings) throws Exception {
        PlanEntry p = new PlanEntry();
        p.date = date; p.meal = meal; p.recipeId = recipe; p.servings = servings;
        s.savePlan(p);
    }

    static PlanEntry meal(Store s, String date, String recipe, int servings) throws Exception {
        plan(s, date, "L", recipe, servings);
        for (PlanEntry p : s.plan(date, date)) if (p.recipeId.equals(recipe)) return p;
        throw new AssertionError("no meal");
    }

    static Item stock(Store s, String name) {
        for (Item i : s.pantry()) if (i.ingredient.name.equals(name)) return i;
        return null;
    }

    static String recipeOf(Store s, String ingredients) throws Exception {
        Recipe r = new Recipe();
        r.name = "R" + ingredients.hashCode();
        r.ingredients = IngredientParser.parseAll(ingredients);
        s.saveRecipe(r);
        return r.id;
    }

    static void cooking() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        s.savePantry("rice", IngredientParser.parse("2 kg rice"));
        s.savePantry("onion", IngredientParser.parse("6 onion"));
        s.savePantry("milk", IngredientParser.parse("1 packet milk"));
        String r = recipeOf(s, "1 cup rice\n2 onion\n100 ml milk\n2 tomato\n1 tsp mustard seeds\nsalt\ncoriander");
        PlanEntry a = meal(s, week, r, 2);
        check(line(s, week, "tomato|").need == 2, "before cooking");
        Cooking.Result res = Cooking.cook(s, a);
        check(res.taken.contains("about 200 g rice") && res.taken.contains("2 onion"), "taken " + res.taken);
        check(res.notInStock.equals(java.util.Arrays.asList("2 tomato")), "short " + res.notInStock);
        check(res.checkByHand.equals(java.util.Arrays.asList("milk")), "units " + res.checkByHand);
        check(stock(s, "rice").ingredient.qty == 1.8 && stock(s, "rice").ingredient.unit.equals("kg"), "rice left");
        check(stock(s, "onion").ingredient.qty == 4, "onion left");
        check(stock(s, "salt").staple && !stock(s, "salt").usedUp(), "staple untouched");
        check(Cooking.isCooked(s, a.id), "flag");
        check(line(s, week, "tomato|") == null && line(s, week, "onion|") == null, "cooked meal leaves the list");
        check(Cooking.cook(s, a).taken.isEmpty() && stock(s, "onion").ingredient.qty == 4, "tap twice");
        Cooking.undo(s, a.id);
        check(stock(s, "rice").ingredient.qty == 2 && stock(s, "onion").ingredient.qty == 6, "undo");
        check(line(s, week, "tomato|").need == 2, "back on the list");
        Cooking.cook(s, a);
        check(stock(s, "onion").ingredient.qty == 4, "cook again after undo");

        // using everything up must not turn into "always in stock"
        PlanEntry b = meal(s, "2026-12-22", recipeOf(s, "6 onion"), 2);
        res = Cooking.cook(s, b);
        check(res.taken.contains("4 onion") && res.notInStock.contains("2 onion"), "partial " + res.taken);
        check(stock(s, "onion").usedUp() && !stock(s, "onion").staple, "used up");
        meal(s, "2026-12-23", recipeOf(s, "1 onion"), 2);
        check(line(s, week, "onion|").need == 1 && line(s, week, "onion|").note.isEmpty(), "used up is listed");

        // typing a new amount is the new truth; older cooking no longer counts against it
        s.savePantry("onion", IngredientParser.parse("10 onion"));
        check(stock(s, "onion").ingredient.qty == 10, "recount");
        Cooking.undo(s, b.id);
        check(stock(s, "onion").ingredient.qty == 10, "undo after recount adds nothing");

        // ticks: bought, cooked, then planned again
        Store t = new Store();
        String eggless = recipeOf(t, "3 tomato");
        PlanEntry first = meal(t, week, eggless, 2);
        t.setBought(week, "tomato|", line(t, week, "tomato|").tickQty, true);
        meal(t, "2026-12-22", recipeOf(t, "1 tomato"), 2);
        check(!line(t, week, "tomato|").ticked, "needs more");
        t.setBought(week, "tomato|", line(t, week, "tomato|").tickQty, true);
        Cooking.cook(t, first);
        check(line(t, week, "tomato|").ticked && line(t, week, "tomato|").need == 1, "still ticked after cooking");
        meal(t, "2026-12-24", recipeOf(t, "2 tomato"), 2);
        check(!line(t, week, "tomato|").ticked && line(t, week, "tomato|").need == 3, "bought ones are gone");

        // stock in grams, recipe in pieces
        t.savePantry("o", IngredientParser.parse("1 kg onion"));
        res = Cooking.cook(t, meal(t, "2026-12-25", recipeOf(t, "2 onion"), 4));
        check(res.taken.equals(java.util.Arrays.asList("about 400 g onion")), "estimate " + res.taken);
        check(stock(t, "onion").ingredient.qty == 0.6, "kg left");
    }

    static boolean rejects(String repo, String json) {
        try {
            Update.parse(repo, json);
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    static void updates() throws Exception {
        String repo = "someone/rasoi";
        String good = "{\"versionCode\":105,\"versionName\":\"0.3.5\",\"apkUrl\":\"https://github.com/someone/rasoi/releases/download/v0.3.5/rasoi.apk\",\"sha256\":\"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\"}";
        Update u = Update.parse(repo, good);
        check(u.newerThan(104) && !u.newerThan(105) && !u.newerThan(106), "only forwards");
        check(u.notes.isEmpty(), "notes optional");
        check(Update.parse(repo, good.replace("{\"versionCode", "{\"notes\":\"New popup\",\"versionCode")).notes.equals("New popup"), "notes");
        u.verify("abc".getBytes("UTF-8"));
        boolean refused = false;
        try { u.verify("abd".getBytes("UTF-8")); } catch (java.io.IOException e) { refused = true; }
        check(refused, "wrong bytes refused");
        check(rejects("other/rasoi", good), "other repo refused");
        check(rejects(repo, good.replace("https://github.com/", "https://evil.example/")), "other host refused");
        check(rejects(repo, good.replace("v0.3.5/", "../")), "path tricks refused");
        check(rejects(repo, "<html>"), "html refused");
        check(Update.manifestUrl(repo).equals("https://github.com/someone/rasoi/releases/latest/download/version.json"), "manifest url");
    }

    static void suggestions() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        check(s.recipe("seed-roti").side && s.recipe("seed-rice").side && !s.recipe("seed-dal").side
                && !s.recipe("seed-curdrice").side && !s.recipe("seed-khichdi").side, "sides");
        Recipe egg = new Recipe();
        egg.name = "Masala omelette"; egg.meals = "BLD"; egg.ingredients = IngredientParser.parseAll("3 eggs");
        s.saveRecipe(egg);
        Recipe brinjal = new Recipe();
        brinjal.name = "Eggplant bharta"; brinjal.meals = "LD"; brinjal.ingredients = IngredientParser.parseAll("2 eggplant");
        s.saveRecipe(brinjal);

        for (long seed = 0; seed < 40; seed++) {
            List<Suggester.Pick> picks = Suggester.week(s, week, week, 0, seed);
            check(picks.size() == 21, "all slots " + picks.size());
            java.util.Map<String, Integer> times = new java.util.HashMap<String, Integer>();
            java.util.Set<String> sameDay = new java.util.HashSet<String>();
            for (Suggester.Pick p : picks) {
                check(!p.main.name.contains("omelette"), "egg suggested");
                check(!p.main.side, "a side as the main");
                check(p.main.meals.contains(p.meal), "wrong meal " + p.main.name + " " + p.meal);
                check(sameDay.add(p.date + p.main.id), "same dish twice in a day, seed " + seed);
                boolean needsSide = !p.meal.equals("B") && p.main.id.matches("seed-(dal|rajma|chole|gobi|bhurji)");
                check(!needsSide || p.side != null, "no side for " + p.main.name);
                check(!p.main.id.matches("seed-(khichdi|curdrice|paratha|idli)") || p.side == null, "extra side");
                Integer n = times.get(p.main.id);
                times.put(p.main.id, n == null ? 1 : n + 1);
            }
            for (int n : times.values()) check(n <= 3, "too repetitive, seed " + seed + " " + times);
        }
        check(Suggester.week(s, week, "2026-12-23", 2, 1).size() == 13, "from Wednesday dinner");
        check(Suggester.week(s, week, "2026-12-28", 0, 1).isEmpty(), "past week");

        // planned slots are left alone, and accepted picks fill the week exactly once
        plan(s, week, "L", "seed-rajma", 2);
        List<Suggester.Pick> picks = Suggester.week(s, week, week, 0, 7);
        check(picks.size() == 20, "taken slot skipped");
        for (Suggester.Pick p : picks) Suggester.add(s, p);
        check(Suggester.week(s, week, week, 0, 8).isEmpty(), "nothing left");

        // what is at home comes first, and dishes from the last days wait
        Store t = new Store();
        Seed.apply(t);
        t.savePantry("a", IngredientParser.parse("1 kg poha"));
        for (String basic : new String[] {"onion", "potato", "peanuts", "green chilli", "curry leaves", "lemon"}) {
            t.savePantry(basic, IngredientParser.parse(basic));
        }
        Suggester.Pick first = Suggester.options(t, week, "B", week, 3, 1).get(0);
        check(first.main.id.equals("seed-poha") && first.why().equals("all at home"), "stock first " + first.dishes() + " " + first.why());
        plan(t, "2026-12-20", "B", "seed-poha", 2);
        check(!Suggester.options(t, week, "B", week, 3, 1).get(0).main.id.equals("seed-poha"), "not two days running");

        // an older record without the side field is still understood
        Store u = new Store();
        u.load("{\"records\":[{\"id\":\"x\",\"type\":\"recipe\",\"updatedAt\":5,\"data\":{\"name\":\"Jeera rice\",\"meals\":\"LD\"}}]}");
        check(u.recipe("x").side, "old record side");
    }

    static String show(List<Ingredient> list) {
        StringBuilder s = new StringBuilder();
        for (Ingredient i : list) s.append(s.length() == 0 ? "" : "; ").append(IngredientParser.format(i));
        return s.toString();
    }

    static void said(List<String> known, String line, String expected) {
        String got = show(Shopping.parseList(line, known));
        check(got.equals(expected), line + " -> " + got);
    }

    static void shopping() throws Exception {
        Store s = new Store();
        Seed.apply(s);
        List<String> known = Shopping.known(s);
        said(known, "2 kg aloo, 1 kg tamatar", "2 kg potato; 1 kg tomato");
        said(known, "do kilo aloo aadha kilo pyaz", "2 kg potato; 0.5 kg onion");
        said(known, "aloo 2 kg tamatar 1kg", "2 kg potato; 1 kg tomato");
        said(known, "pav kilo adrak and dhaniya", "250 g ginger; 1 coriander");
        said(known, "1 dozen kela aur 2 packet doodh", "12 banana; 2 packet milk");
        said(known, "1 1/2 kg gobhi 500g paneer", "1.5 kg cauliflower; 500 g paneer");
        said(known, "shimla mirch 250 gm", "250 g capsicum");
        said(known, "2 gaddi palak; 3 lauki", "2 bunch spinach; 3 bottle gourd");
        said(known, "  ", "");

        check("onion".equals(Names.find("Fresh Onion (Pyaz)", known)), "bracket name");
        check("ketchup".equals(Names.find("Kissan Tomato Ketchup", known)), "ketchup is not tomato");
        check("chips".equals(Names.find("Lays Onion Flavour Chips", known)), "chips are not onion");
        check("soup".equals(Names.find("Knorr Tomato Soup", known)), "soup is not tomato");
        check("cheese bites".equals(Names.find("Potato Cheese Bites 235 gm", known)), "bites are not potato");
        check("biscuits".equals(Names.find("Britannia Chocolate Biscuits", known)), "the last word names it");
        check("chole masala".equals(Names.find("MDH Chole Masala 100 g", known)), "longest match");
        check("cabbage".equals(Names.find("Patta Gobi 1 pc", known)), "cabbage");
        check(Names.find("Delivery fee", known) == null && Names.find("Total bill 450", known) == null, "not groceries");

        // an order screen: name, then size and count underneath, price at the side
        String order = show(Shopping.fromText(java.util.Arrays.asList(
                "Your order", "Onion (Pyaz)", "1 kg x 2  ₹78", "Amul Taaza Toned Milk", "500 ml x 3  ₹84",
                "Kissan Tomato Ketchup", "950 g x 1", "Banana Robusta", "6 pcs  ₹45", "Delivery fee ₹25",
                "Fresh Paneer 200 g  x1", "Handling charge"), known));
        check(order.equals("2 kg onion; 1500 ml milk; 950 g ketchup; 6 banana; 200 g paneer"), "order: " + order);

        // a printed bill: columns are item, quantity, rate, amount
        String bill = show(Shopping.fromText(java.util.Arrays.asList(
                "AVENUE SUPERMARTS LTD", "TATA SALT 1KG  2  28.00  56.00", "TOOR DAL LOOSE  0.512  160.00  81.92",
                "LIFEBUOY SOAP  4  30.00  120.00", "BASMATI RICE 5KG  1  450.00  450.00", "Items: 4  Qty: 7"), known));
        check(bill.equals("2 kg salt; 0.51 kg toor dal; 5 kg basmati rice"), "bill: " + bill);

        List<Shopping.Box> boxes = java.util.Arrays.asList(new Shopping.Box("28.00", 300, 101, 121),
                new Shopping.Box("TATA SALT 1KG", 10, 100, 120), new Shopping.Box("next line", 10, 130, 150));
        check(Shopping.rows(boxes).equals(java.util.Arrays.asList("TATA SALT 1KG  28.00", "next line")), "rows " + Shopping.rows(boxes));

        // read off a picture: unknown products are listed unticked, not dropped
        Store memory = new Store();
        List<String> screen = java.util.Arrays.asList("Your order", "0nion (Pyaz)", "1 kg x 2  ₹78",
                "Amul Butter Pasteurised", "1OOg x 1  ₹62", "Haldiram Soan Papdi", "250 g x 1  ₹140",
                "Fresh Panecr 200 g  x1", "Delivery fee ₹25", "Item total  ₹305", "12 Made Up Road, Gurgaon",
                "Arriving in 10 mins");
        String read = lines(Shopping.readBill(screen, known, memory));
        check(read.equals("2 kg onion; 100 g butter; -250 g haldiram soan papdi; 200 g paneer"), "screen: " + read);
        String unknownBill = lines(Shopping.readBill(java.util.Arrays.asList("AVENUE SUPERMARTS LTD",
                "MARIE GOLD BISCUIT  2  30.00  60.00", "VIM BAR 300G  1  28.00  28.00", "NAPHTHALENE BALLS 100G  1  40.00  40.00", "Items: 3  Qty: 4",
                "TOTAL  88.00"), known, memory));
        check(unknownBill.equals("2 biscuits; -300 g dishwash; -100 g naphthalene balls"), "bill: " + unknownBill);
        check(GroceryPlanner.category("dishwash").equals("Household")
                && GroceryPlanner.category("biscuits").equals("Snacks & drinks")
                && GroceryPlanner.category("atta").equals(GroceryPlanner.CATEGORIES[2]), "shelves");

        // corrections are remembered; unticking a known grocery teaches nothing
        List<Invoice.Line> first = Shopping.readBill(screen, known, memory);
        Shopping.learn(memory, first.get(2), true, IngredientParser.parse("250 g soan papdi"));
        Shopping.learn(memory, first.get(0), false, null);
        check(memory.save().contains("\"was\":\"250 g haldiram soan papdi\""), "the pair is kept: " + memory.save());
        // a changed amount is kept for later, the line is not replayed with it
        Shopping.learn(memory, first.get(1), true, IngredientParser.parse("2 kg butter"));
        check(memory.save().contains("billfix:amul butter pasteurised"), "amount fix kept");
        read = lines(Shopping.readBill(screen, known, memory));
        check(read.equals("2 kg onion; 100 g butter; 250 g soan papdi; 200 g paneer"), "learnt: " + read);
        Shopping.learn(memory, Shopping.readBill(screen, known, memory).get(2), false, null);
        check(lines(Shopping.readBill(screen, known, memory)).contains("-250 g haldiram"), "forgotten");

        // a tilted photo: the price sits lower than its name, further to the right
        List<Shopping.Box> askew = java.util.Arrays.asList(
                new Shopping.Box("TATA SALT 1KG", 10, 100, 120, 0.1), new Shopping.Box("28.00", 600, 159, 179, 0.1),
                new Shopping.Box("SUGAR 1KG", 10, 140, 160, 0.1), new Shopping.Box("45.00", 600, 199, 219, 0.1));
        check(Shopping.rows(askew).equals(java.util.Arrays.asList("TATA SALT 1KG  28.00", "SUGAR 1KG  45.00")),
                "tilt " + Shopping.rows(askew));

        String wrapped = lines(Shopping.readBill(java.util.Arrays.asList(
                "1  551  Safeda /  99.00  0.00  1  99.00  0.00  99.00", "220  Banganapalli", "800  Mango (HSN-",
                "2  890  Amul Salted  60.00  0.00  1  53.57  6.00  60.00", "126  Butter (HSN-",
                "Place of Supply: Haryana  PAN AAECT6220G", "B0DY8CQ9W4 (B0DY8CQ9W4) 2 x 28.00"), known, null));
        check(wrapped.equals("1 mango; 1 butter"), "wrapped: " + wrapped);

        // as the phone really reads an order screen: the price lands between the name and the size
        String split = lines(Shopping.readBill(java.util.Arrays.asList("Order summary", "Amul Taaza Toned Milk", "₹84",
                "500 ml x 3", "Fresh Coriander (Dhaniya)", "₹15", "100 g x 1", "Banana Robusta", "₹45", "6 pcs",
                "Haldiram Soan Papdi", "₹140", "250 g x 1", "Delivery fee", "₹25"), known, null));
        check(split.equals("1500 ml milk; 100 g coriander; 6 banana; -250 g haldiram soan papdi"), "split: " + split);

        List<List<Ingredient>> two = new java.util.ArrayList<List<Ingredient>>();
        two.add(IngredientParser.parseAll("1 kg onion\n200 g paneer"));
        two.add(IngredientParser.parseAll("200 g paneer\n2 kg potato"));
        List<List<Ingredient>> none = new java.util.ArrayList<List<Ingredient>>();
        check(show(Shopping.combine(two, none)).equals("1 kg onion; 200 g paneer; 2 kg potato"), "overlap");
        check(show(Shopping.combine(none, two)).equals("1 kg onion; 400 g paneer; 2 kg potato"), "two invoices add up");

        // an invoice has codes, tax and discount columns around the quantity
        String invoice = show(Shopping.fromText(java.util.Arrays.asList(
                "Tax Invoice", "Sr  Item  HSN  Qty  Rate  Disc  Taxable  CGST%  SGST%  Total",
                "1  Onion (Pyaz) 1 kg  07031010  2  39.00  0.00  78.00  0.00  0.00  78.00",
                "2  Tata Salt 1 kg  25010020  1  28.00  0.00  28.00  2.50  0.70  29.40",
                "3  Amul Toned Milk 500 ml  04012000  3  28.00  0.00  84.00  2.50%  2.10  88.20",
                "4  Coriander 100 g  07099990  1  15.00  2.50  12.50  12.50  12.50"), known));
        check(invoice.equals("2 kg onion; 1 kg salt; 1500 ml milk; 100 g coriander"), "invoice: " + invoice);

        // into the pantry: top up, convert, new row, staple untouched
        s.savePantry("r", IngredientParser.parse("2 kg rice"));
        s.savePantry("o", IngredientParser.parse("6 onion"));
        int rows = s.pantry().size();
        Shopping.addToPantry(s, Shopping.parseList("1 kg chawal, 1 kg pyaz, 1 kg salt, 500 g paneer", known));
        check(stock(s, "rice").ingredient.qty == 3, "rice added " + stock(s, "rice").ingredient.qty);
        check(stock(s, "onion").ingredient.qty == 16, "kg onions into a count " + stock(s, "onion").ingredient.qty);
        check(stock(s, "salt").staple && s.pantry().size() == rows + 1, "staple and new row");
        Shopping.addToPantry(s, Shopping.parseList("250 g paneer", known));
        check(stock(s, "paneer").ingredient.qty == 750 && s.pantry().size() == rows + 1, "paneer topped up");

        // use it all, then buy again
        Recipe r = new Recipe();
        r.name = "All rice"; r.ingredients = IngredientParser.parseAll("3 kg rice");
        s.saveRecipe(r);
        Cooking.cook(s, meal(s, "2026-12-22", r.id, 2));
        check(stock(s, "rice").usedUp(), "used up");
        Shopping.addToPantry(s, Shopping.parseList("1 kg rice", known));
        check(stock(s, "rice").ingredient.qty == 1, "bought after using up " + stock(s, "rice").ingredient.qty);
        s.savePantry("r", IngredientParser.parse("4 kg rice"));
        check(stock(s, "rice").ingredient.qty == 4, "recount wins");
    }

    static String lines(List<Invoice.Line> lines) {
        StringBuilder s = new StringBuilder();
        for (Invoice.Line l : lines) {
            s.append(s.length() == 0 ? "" : "; ").append(l.food ? "" : "-").append(IngredientParser.format(l.item));
        }
        return s.toString();
    }

    static void gemini() throws Exception {
        final List<String> known = java.util.Arrays.asList("onion", "milk");
        final String[] seen = new String[3];
        com.sun.net.httpserver.HttpServer server =
                com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        final int[] calls = {0};
        server.createContext("/i", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange e) throws java.io.IOException {
                java.util.Scanner in = new java.util.Scanner(e.getRequestBody(), "UTF-8").useDelimiter("\\A");
                seen[0] = in.next();
                seen[1] = e.getRequestHeaders().getFirst("x-goog-api-key");
                seen[2] = e.getRequestURI().toString();
                int code = 200;
                String body = "{\"steps\":[{\"type\":\"thought\"},{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":"
                        + org.json.JSONObject.quote("{\"items\":[{\"name\":\"Pyaz\",\"qty\":2,\"unit\":\"kg\"},"
                        + "{\"name\":\"milk\",\"qty\":3,\"unit\":\"pc\"},{\"name\":\"\",\"qty\":1,\"unit\":\"g\"}]}") + "}]}]}";
                if (++calls[0] == 1) { code = 429; body = "{\"error\":{\"message\":\"quota\"}}"; }
                if ("bad".equals(seen[1])) { code = 400; body = "{\"error\":{\"message\":\"API key not valid\"}}"; }
                byte[] out = body.getBytes("UTF-8");
                e.sendResponseHeaders(code, out.length);
                e.getResponseBody().write(out);
                e.close();
            }
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/i";
        List<Ingredient> got = GeminiClient.read(url, "test-key", java.util.Arrays.asList("QUJD"), known);
        check(show(got).equals("2 kg onion; 3 milk"), "gemini " + show(got));
        check(calls[0] == 2 && seen[0].contains("gemini-3.5-flash-lite"), "falls back when busy");
        org.json.JSONObject sent = new org.json.JSONObject(seen[0]);
        check(!sent.getBoolean("store") && seen[1].equals("test-key") && !seen[2].contains("test-key"), "request");
        check(sent.getJSONArray("input").length() == 2, "one picture and the question");
        try {
            GeminiClient.read(url, "bad", java.util.Arrays.asList("QUJD"), known);
            check(false, "bad key accepted");
        } catch (java.io.IOException e) {
            check(e.getMessage().contains("API key not valid"), e.getMessage());
        }
        server.stop(0);
    }

    // ---- invoices read from a PDF's own text; every name, code and price here is made up ----

    /** A phrase laid out like PDF text: each word 4.5 points a letter, 2.5 apart. */
    static void at(List<Invoice.Word> words, int page, float x, float y, String phrase) {
        for (String w : phrase.split(" ")) {
            words.add(new Invoice.Word(page, x, x + 4.5f * w.length(), y, w));
            x += 4.5f * w.length() + 2.5f;
        }
    }

    static String listed(List<Invoice.Line> lines) {
        StringBuilder s = new StringBuilder();
        for (Invoice.Line l : lines) s.append(l.food ? "" : "-").append(IngredientParser.format(l.item)).append("; ");
        return s.toString();
    }

    static void marketHeading(List<Invoice.Word> w, int page) {
        at(w, page, 40, 100, "Sl.");
        at(w, page, 309, 100, "Unit");
        at(w, page, 54, 105, "Description");
        at(w, page, 344, 105, "Qty");
        at(w, page, 40, 110, "No");
        at(w, page, 309, 110, "Price");
        at(w, page, 481, 110, "Amount");
    }

    static void invoices() {
        List<String> known = Arrays.asList("paneer", "milk", "cheese", "onion");

        // Numbered rows with the number on the first line; one row carries on over the page break,
        // numbering restarts with a second seller, and footers are not items.
        List<Invoice.Word> w = new ArrayList<Invoice.Word>();
        marketHeading(w, 1);
        at(w, 1, 45, 124, "1");
        at(w, 1, 54, 122, "Example Dairy Toned Milk Pouch, 500 mL");
        at(w, 1, 54, 132, "| B000000001 ( B000000001 ) Rs.30.00");
        at(w, 1, 348, 137, "3");
        at(w, 1, 54, 150, "HSN:04012000");
        at(w, 1, 45, 170, "2");
        at(w, 1, 54, 168, "Sample Foods Potato Cheese Bites 200 gm");
        at(w, 1, 100, 230, "*Sample Seller Services footer");
        marketHeading(w, 2);
        at(w, 2, 54, 122, "HSN:20049000");
        at(w, 2, 348, 123, "2");
        at(w, 2, 45, 140, "3");
        at(w, 2, 54, 138, "Example Protein Bread (25g Protein) - 200 gm");
        at(w, 2, 348, 142, "1");
        at(w, 2, 54, 150, "HSN:19059090");
        at(w, 2, 40, 170, "TOTAL:");
        marketHeading(w, 3);
        at(w, 3, 45, 124, "1");
        at(w, 3, 54, 122, "Brand Skin Repair Cream 100g");
        at(w, 3, 348, 127, "1");
        at(w, 3, 54, 140, "HSN:33049910");
        at(w, 3, 40, 160, "TOTAL:");
        String got = listed(Invoice.merge(Invoice.read(w, known)));
        check(got.equals("1.5 l milk; 400 g cheese bites; 200 g bread; "
                + "-100 g brand skin repair cream; "), got);

        // The number sits halfway down a wrapped row, and the tax code has its own column.
        w = new ArrayList<Invoice.Word>();
        at(w, 1, 36, 100, "SR");
        at(w, 1, 64, 100, "Item &");
        at(w, 1, 162, 106, "HSN");
        at(w, 1, 196, 106, "Qty");
        at(w, 1, 36, 112, "No");
        at(w, 1, 54, 112, "Description");
        at(w, 1, 112, 112, "MRP");
        at(w, 1, 58, 134, "Sample Full");
        at(w, 1, 58, 147, "Cream Milk |");
        at(w, 1, 39, 153, "1");
        at(w, 1, 154, 153, "04012000");
        at(w, 1, 201, 153, "2");
        at(w, 1, 60, 160, "Pouch (500");
        at(w, 1, 71, 173, "ml)");
        at(w, 1, 62, 190, "Banana");
        at(w, 1, 39, 203, "2");
        at(w, 1, 60, 203, "Robusta 3");
        at(w, 1, 154, 203, "08039010");
        at(w, 1, 201, 203, "1");
        at(w, 1, 72, 216, "pcs");
        at(w, 1, 36, 240, "Item Total");
        got = listed(Invoice.merge(Invoice.read(w, known)));
        check(got.equals("1 l milk; 3 banana; "), got);

        // A code column between the number and the name, then a page of fees.
        w = new ArrayList<Invoice.Word>();
        at(w, 1, 32, 100, "Sr. no");
        at(w, 1, 64, 100, "UPC");
        at(w, 1, 78, 100, "Item Description");
        at(w, 1, 160, 100, "MRP");
        at(w, 1, 205, 100, "Qty.");
        at(w, 1, 32, 116, "1");
        at(w, 1, 64, 116, "551");
        at(w, 1, 78, 116, "Fresh");
        at(w, 1, 160, 116, "60.00");
        at(w, 1, 207, 116, "2");
        at(w, 1, 64, 124, "220");
        at(w, 1, 78, 124, "Paneer(Pack)");
        at(w, 1, 78, 132, "(HSN-");
        at(w, 1, 78, 140, "04069000)");
        at(w, 1, 32, 160, "Total");
        at(w, 2, 14, 100, "Sr. no");
        at(w, 2, 50, 100, "HSN Code");
        at(w, 2, 110, 100, "Item Description");
        at(w, 2, 200, 100, "MRP");
        at(w, 2, 268, 100, "Qty.");
        at(w, 2, 14, 114, "1");
        at(w, 2, 50, 114, "996813");
        at(w, 2, 110, 114, "Delivery charge");
        at(w, 2, 270, 114, "1");
        at(w, 2, 14, 130, "Total");
        got = listed(Invoice.merge(Invoice.read(w, known)));
        check(got.equals("2 packet paneer; -1 delivery charge; "), got);

        // No item table, so the caller turns to the picture reader.
        w = new ArrayList<Invoice.Word>();
        at(w, 1, 40, 100, "Thank you for shopping");
        check(Invoice.read(w, known).isEmpty(), "no table");
    }

    // ---- picture cards: pack sizes, one-tap stock changes and photo lookup ----

    static void pictures() throws Exception {
        check(Packs.pack("milk").qty == 500 && Packs.pack("milk").unit.equals("ml"), "milk pack");
        check(Packs.pack("coriander").unit.equals("bunch"), "coriander pack");
        check(Packs.pack("coriander powder").unit.equals("g"), "powder pack");
        check(Packs.step("milk", "l") == 0.5, "milk step in litres");
        check(Packs.step("onion", "") == 1, "counted onions");
        check(Packs.step("atta", "g") == 1000, "atta step");

        Store s = new Store();
        s.savePantry("p1", new Ingredient("milk", 1, "l"));
        Shopping.adjust(s, s.pantry().get(0), 0.5);
        check(s.pantry().get(0).ingredient.qty == 1.5, "plus");
        Shopping.adjust(s, s.pantry().get(0), -5);
        check(s.pantry().get(0).usedUp(), "minus stops at zero");
        Shopping.adjust(s, s.pantry().get(0), 0.5);
        check(s.pantry().get(0).ingredient.qty == 0.5, "plus after empty");
        s.savePantry("p2", new Ingredient("salt", 0, ""));
        String before = s.save();
        for (Item x : s.pantry()) if (x.staple) Shopping.adjust(s, x, 1);
        check(s.save().equals(before), "a staple has no amount to change");

        check(Photos.key("Green Chillies").equals("green-chilli"), "key");
        check(Photos.title("Poha").equals("Pohay") && Photos.title("something else") == null, "titles");
        check(Photos.searchUrl("aloo & gobi").endsWith("gsrsearch=aloo+%26+gobi"), "encoded");
        check(Photos.searchUrl("x").contains("pilicense=free"), "free licences only");
        Photos.Found f = Photos.parse("{\"query\":{\"pages\":[{\"thumbnail\":{\"source\":"
                + "\"https://upload.wikimedia.org/a.jpg\"},\"pageimage\":\"A.jpg\"}]}}");
        check(f.url.endsWith("a.jpg") && f.file.equals("A.jpg"), "found");
        check(Photos.parse("{\"query\":{\"pages\":[{\"thumbnail\":{\"source\":\"https://example.com/a.jpg\"}}]}}")
                == null, "other hosts refused");
        check(Photos.parse("{}") == null, "nothing found");
        String credit = Photos.parseCredit("{\"query\":{\"pages\":[{\"imageinfo\":[{\"extmetadata\":{"
                + "\"Artist\":{\"value\":\"<a href='x'>A Cook</a>\"},\"LicenseShortName\":{\"value\":\"CC BY 4.0\"}}}]}]}}");
        check(credit.equals("A Cook, CC BY 4.0"), credit);
        check(Photos.emoji("paneer bhurji").equals("🧀") && Photos.emoji("qqq").equals("🍽️"), "emoji");

        Store starters = new Store();
        Seed.apply(starters);
        for (Recipe r : starters.recipes()) {
            if (java.util.Arrays.asList(Seed.QUICK_SIDES).contains(r.name)) check(r.side, r.name + " is a side");
            else check(Photos.pick(r.name) != null, "picked photo for " + r.name);
        }
        sides();
        check(Photos.pick("POHA").equals(Photos.pick("poha")) && Photos.pick("Kadhi") == null, "picks by name");
        check(Photos.pickUrl("A & B.jpg").endsWith("titles=File%3AA+%26+B.jpg")
                && Photos.pickUrl("a").contains("iiurlwidth=500"), "a small copy is asked for");
        String picked = "{\"query\":{\"pages\":[{\"imageinfo\":[{\"thumburl\":"
                + "\"https://upload.wikimedia.org/t/500px-a.jpg\",\"extmetadata\":{"
                + "\"LicenseShortName\":{\"value\":\"CC0\"}}}]}]}}";
        check(Photos.parsePick(picked, "A.jpg").url.endsWith("500px-a.jpg")
                && Photos.parseCredit(picked).equals("CC0"), "picked file read");
        check(Photos.parsePick("{\"query\":{\"pages\":[{\"missing\":true}]}}", "A.jpg") == null, "file gone");
        check(Photos.parsePick(picked.replace("upload.wikimedia.org", "example.com"), "A.jpg") == null,
                "other hosts refused for picks");
        String resized = picked.replace("upload.wikimedia.org", "thumb.wikimedia.org");
        check(Photos.parsePick(resized, "A.jpg").url.startsWith("https://thumb.wikimedia.org/"), "resized copies");
        check(Photos.parse("{\"query\":{\"pages\":[{\"thumbnail\":{\"source\":"
                + "\"https://thumb.wikimedia.org/a.jpg\"}}]}}") != null, "resized article pictures");
        check(Photos.parse("{\"query\":{\"pages\":[{\"thumbnail\":{\"source\":"
                + "\"https://thumb.wikimedia.org.example.com/a.jpg\"}}]}}") == null, "look-alike refused");
        check(Photos.pickCredit(picked, "Aloo gobi.jpg").equals("Paul Goyette, CC0")
                && Photos.pickCredit(picked, "A.jpg").equals("CC0"), "author filled in");
    }

    static void sides() throws Exception {
        Store s = new Store();
        Seed.apply(s);
        int recipes = s.recipes().size();
        Seed.addSides(s);
        check(s.recipes().size() == recipes, "sides added once");
        s.delete("seed-side-salad");
        Seed.addSides(s);
        check(s.recipes().size() == recipes - 1, "a deleted side stays deleted");
        Store mine = new Store();
        Recipe curd = new Recipe();
        curd.name = "curd";
        mine.saveRecipe(curd);
        Seed.addSides(mine);
        check(mine.recipes().size() == 3, "your own curd is not doubled");

        PlanEntry typed = new PlanEntry();
        typed.date = "2026-03-02";
        typed.title = "Pickle";
        typed.side = true;
        s.savePlan(typed);
        PlanEntry main = new PlanEntry();
        main.date = "2026-03-02";
        main.title = "Leftovers";
        s.savePlan(main);
        Store again = new Store();
        again.load(s.save());
        List<PlanEntry> day = again.plan("2026-03-02", "2026-03-02");
        check(day.size() == 2 && day.get(0).isSide(null) && !day.get(1).isSide(null), "typed side kept");
        check(day.get(1).isSide(s.recipe("seed-side-curd")) && !day.get(0).isSide(s.recipe("seed-dal")),
                "a recipe says whether it is a side");
        check(!day.get(0).isSide(s.recipe("seed-roti")) && !day.get(0).isSide(s.recipe("seed-rice")),
                "rice and roti are main course");
        check(s.recipe("seed-roti").side && s.recipe("seed-rice").side, "still only suggested beside a main");
        for (Recipe r : s.recipes()) {
            check(r.underSides() == java.util.Arrays.asList(Seed.QUICK_SIDES).contains(r.name),
                    "under sides: " + r.name);
        }
        day.get(0).title = "Roti";
        check(!day.get(0).isSide(null), "a typed roti is main course too");
        for (Suggester.Pick p : Suggester.week(s, "2026-03-02", "2026-03-02", 0, 3)) {
            if (p.side != null) {
                check(!java.util.Arrays.asList(Seed.QUICK_SIDES).contains(p.side.name), "grain side " + p.side.name);
            }
        }
    }

    // ---- recipe videos ----

    static void videos() throws Exception {
        String clean = "https://www.youtube.com/watch?v=abcDEF_-123";
        for (String in : new String[] {clean, "https://youtu.be/abcDEF_-123?si=tracking",
                "Watch this https://youtube.com/shorts/abcDEF_-123 now", "youtu.be/abcDEF_-123",
                "https://m.youtube.com/watch?app=desktop&v=abcDEF_-123&feature=share",
                "https://www.youtube.com/live/abcDEF_-123"}) {
            check(Videos.link(in).equals(clean), in);
        }
        check(Videos.link("https://youtu.be/abcDEF_-123?t=90").equals(clean + "&t=90"), "start time");
        for (String in : new String[] {"", "https://example.com/watch?v=abcDEF_-123",
                "https://youtube.com.example.com/watch?v=abcDEF_-123", "https://notyoutube.com/watch?v=abcDEF_-123",
                "https://example.com/youtu.be/abcDEF_-123", "https://youtu.be/short",
                "https://youtu.be/abcDEF_-1234", "intent://youtube", "javascript:alert(1)"}) {
            check(Videos.link(in).isEmpty(), in);
        }
        check(Videos.link(null).isEmpty(), "no text");
        check(Videos.thumbnail(clean + "&t=90").equals("https://i.ytimg.com/vi/abcDEF_-123/hqdefault.jpg"),
                "thumbnail");
        check(Videos.thumbnail("https://example.com/a").isEmpty(), "no thumbnail");
        check(Videos.search("Aloo gobi").endsWith("search_query=Aloo+gobi+recipe"), "search");

        Store s = new Store();
        Recipe r = new Recipe();
        r.name = "Test";
        r.video = clean;
        s.saveRecipe(r);
        Store other = new Store();
        other.merge(s.toArray());
        check(other.recipe(r.id).video.equals(clean), "video syncs");
    }

    // ---- Instagram reels ----

    static void pins() throws Exception {
        String clean = "https://www.pinterest.com/pin/533113674639273155/";
        for (String in : new String[] {clean, "https://in.pinterest.com/pin/paneer-butter-masala--533113674639273155/",
                "https://www.pinterest.co.uk/pin/533113674639273155", "pinterest.com/pin/533113674639273155/?mt=login",
                "https://www.pinterest.com/pin/533113674639273155/sent/?invite_code=abc&sender=1&sfo=1",
                "Look https://pinterest.com.au/pin/533113674639273155/ yum"}) {
            check(Videos.pin(in).equals(clean), in);
        }
        String shortLink = "https://pin.it/4fGh7JkLm";
        for (String in : new String[] {shortLink, "Check out this pin " + shortLink, "pin.it/4fGh7JkLm"}) {
            check(Videos.pin(in).equals(shortLink) && Videos.shortPin(in), in);
        }
        check(!Videos.shortPin(clean), "a full link is not short");
        for (String in : new String[] {"https://www.pinterest.com/someone/dinner/", "https://pin.it/", "https://spin.it/abcdef",
                "https://evil.example/pin.it/abcdef", "https://pinterest.com.evil.example/pin/533113674639273155/",
                "https://youtu.be/abcDEF_-123", "https://www.instagram.com/reel/C9abc_DE-12/", ""}) {
            check(Videos.pin(in).isEmpty(), in);
        }
        check(Videos.pin(null).isEmpty(), "no text");
        check(Videos.link(shortLink).isEmpty() && Videos.reel(shortLink).isEmpty(), "a pin is only a pin");
        check(Videos.pinAbout(clean).equals("https://www.pinterest.com/oembed.json?url="
                + "https%3A%2F%2Fwww.pinterest.com%2Fpin%2F533113674639273155%2F"), "where a pin is described");
        check(Videos.pinAbout(shortLink).isEmpty(), "a short link has to be followed first");
        check(Videos.pinPicture("{\"thumbnail_url\":\"https://i.pinimg.com/236x/7d/47/a.jpg\"}")
                .equals("https://i.pinimg.com/474x/7d/47/a.jpg"), "pin picture");
        check(Videos.pinPicture("{\"thumbnail_url\":\"https://elsewhere.example/a.jpg\"}").isEmpty()
                && Videos.pinPicture("{\"error\":\"not found\"}").isEmpty()
                && Videos.pinPicture("<html>").isEmpty(), "no pin picture");

        Store a = new Store(), b = new Store();
        Recipe r = new Recipe();
        r.name = "Pinned paneer";
        r.pin = shortLink;
        a.saveRecipe(r);
        b.merge(a.toArray());
        check(b.recipe(r.id).pin.equals(shortLink), "a pin reaches the other phone");
    }

    static void tags() throws Exception {
        Store a = new Store();
        Seed.apply(a);
        Seed.addSides(a);
        MoreRecipes.add(a);
        int same = 0, close = 0, none = 0, healthy = 0, easy = 0, tasty = 0;
        Recipe dal = null, paneer = null, poha = null;
        StringBuilder spread = new StringBuilder();
        for (Recipe r : a.recipes()) {
            int health = Tags.health(r), ease = Tags.ease(r).score;
            check(health >= 0 && health <= 5 && ease >= 1 && ease <= 5, "tags in range: " + r.name);
            if (health >= Tags.GOOD) healthy++;
            if (ease >= Tags.GOOD) easy++;
            if (Tags.taste(a, r) >= Tags.GOOD) tasty++;
            Tags.Public p = Tags.published(r.name);
            if (p == null) none++; else if (p.like.isEmpty()) same++; else close++;
            if (r.name.equals("Dal tadka")) dal = r;
            if (r.name.equals("Paneer butter masala")) paneer = r;
            if (r.name.equals("Poha")) poha = r;
            spread.append(r.name).append(' ').append(health).append('/').append(ease).append(", ");
        }
        System.out.println("Tags: public " + same + " same, " + close + " close, " + none + " none; healthy "
                + healthy + ", easy " + easy + ", tasty " + tasty + " of " + a.recipes().size());
        System.out.println(spread);
        check(Tags.ease(poha).score > Tags.ease(paneer).score, "poha is easier than paneer butter masala");
        check(Tags.health(dal) >= 4 && Tags.healthWords(dal).length() > 0, "dal is on the healthier side");
        check(Tags.ease(paneer).extras.size() >= 1, "paneer counts as dearer");
        check(Tags.taste(a, dal) == 4.2 && Tags.stars(a, dal).equals("\u2605 4.2"), "public score");
        check(Tags.words(a, poha).contains("easy") && Tags.words(a, poha).contains("quick"), "search words");

        Tags.Ease guess = Tags.ease(a, poha);
        check(!guess.own && guess.minutes == Tags.ease(poha).minutes, "estimate until a time is set");
        Tags.setTime(a, poha.id, 120);
        Tags.Ease slow = Tags.ease(a, poha);
        check(slow.own && slow.minutes == 120 && slow.score < guess.score, "a long time makes it less easy");
        check(!Tags.words(a, poha).contains("quick") && !Tags.words(a, poha).contains("easy"), "search follows the time");
        Store other = new Store();
        other.merge(a.toArray());
        check(Tags.time(other, poha.id) == 120, "the time syncs");
        Tags.setTime(a, poha.id, 9999);
        check(Tags.time(a, poha.id) == Tags.LONGEST, "time is capped");
        Tags.setTime(a, poha.id, 0);
        check(!Tags.ease(a, poha).own && Tags.ease(a, poha).score == guess.score, "back to the estimate");
        other.merge(a.toArray());
        check(Tags.time(other, poha.id) == 0, "going back to the estimate syncs too");

        Tags.rate(a, "person:1", dal.id, 2);
        check(Tags.taste(a, dal) == 2 && Tags.stars(a, dal).equals("\u2605 2"), "your own stars replace the public score");
        Tags.rate(a, "person:2", dal.id, 5);
        check(Tags.taste(a, dal) == 3.5, "both of you: the average");
        Store b = new Store();
        b.merge(a.toArray());
        check(Tags.rating(b, "person:2", dal.id) == 5, "a rating reaches the other phone");
        Tags.rate(a, "person:1", dal.id, 0);
        Tags.rate(a, "person:2", dal.id, 0);
        check(Tags.taste(a, dal) == 4.2, "taking the stars back shows the public score again");
        Recipe own = new Recipe();
        own.name = "Something new";
        check(Tags.taste(a, own) == 0 && Tags.stars(a, own).isEmpty() && Tags.health(own) == 0, "nothing known");
    }

    static void reels() throws Exception {
        String clean = "https://www.instagram.com/reel/C9abc_DE-12/";
        for (String in : new String[] {clean, "https://www.instagram.com/reel/C9abc_DE-12/?igsh=tracking",
                "instagram.com/reels/C9abc_DE-12", "Look https://instagram.com/some.cook/reel/C9abc_DE-12/ yum"}) {
            check(Videos.reel(in).equals(clean), in);
        }
        check(Videos.reel("https://www.instagram.com/p/C9abc_DE-12/").equals("https://www.instagram.com/p/C9abc_DE-12/"),
                "post");
        String share = "https://www.instagram.com/share/reel/BAabc12345/";
        check(Videos.reel(share + "?x=1").equals(share), "share form keeps its own code");
        check(Videos.reel(share).equals(share) && Videos.reel(Videos.reel(share)).equals(share), "stable");
        for (String in : new String[] {"", "https://www.instagram.com/some.cook/",
                "https://www.instagram.com/reels/audio/123456789/", "https://instagram.com.example.com/reel/C9abc_DE-12",
                "https://notinstagram.com/reel/C9abc_DE-12", "https://example.com/instagram.com/reel/C9abc_DE-12",
                "https://youtu.be/abcDEF_-123"}) {
            check(Videos.reel(in).isEmpty(), in);
        }
        check(Videos.link(clean).isEmpty(), "a reel is not a YouTube video");

        Store s = new Store();
        Recipe r = new Recipe();
        r.name = "Test";
        r.reel = clean;
        r.video = "https://www.youtube.com/watch?v=abcDEF_-123";
        s.saveRecipe(r);
        Store other = new Store();
        other.merge(s.toArray());
        check(other.recipe(r.id).reel.equals(clean) && !other.recipe(r.id).video.isEmpty(), "both sync");
    }

    // ---- reel covers ----

    static void covers() throws Exception {
        Store s = new Store();
        Recipe r = new Recipe();
        r.name = "Test";
        r.reel = "https://www.instagram.com/reel/C9abc_DE-12/";
        s.saveRecipe(r);
        check(s.cover(r.id).isEmpty(), "no cover yet");
        s.saveCover(r.id, r.reel, "abcd");
        check(s.cover(r.id).equals("abcd"), "cover");
        Store other = new Store();
        other.merge(s.toArray());
        check(other.cover(r.id).equals("abcd"), "cover syncs");
        r.reel = "https://www.instagram.com/reel/DIFFERENT00/";
        s.saveRecipe(r);
        check(s.cover(r.id).isEmpty(), "a new link drops the old picture");
        r.reel = "https://www.instagram.com/reel/C9abc_DE-12/";
        s.saveRecipe(r);
        s.removeCover(r.id);
        check(s.cover(r.id).isEmpty() && !s.save().contains("abcd"), "picture removed, not just hidden");
        other.merge(s.toArray());
        check(other.cover(r.id).isEmpty(), "removal syncs");
        boolean refused = false;
        try {
            s.saveCover(r.id, r.reel, new String(new char[Store.COVER_LIMIT + 1]).replace('\0', 'a'));
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check(refused, "too big for a sheet cell");
    }

    /** Makes every tick look that many days older. */
    static void age(Store s, int days) throws Exception {
        org.json.JSONArray all = s.toArray();
        for (int i = 0; i < all.length(); i++) {
            org.json.JSONObject r = all.getJSONObject(i);
            if (!r.getString("type").equals("got")) continue;
            org.json.JSONObject d = r.getJSONObject("data");
            d.put("at", d.getLong("at") - days * 24L * 60 * 60 * 1000);
            r.put("updatedAt", r.getLong("updatedAt") + 1);
        }
        s.merge(all);
    }

    /** Puts a record's date that many days before now, keeping entries counted against it. */
    static void backdate(Store s, String id, long now, double days) throws Exception {
        org.json.JSONArray all = s.toArray();
        long was = 0, at = now - (long) (days * 24 * 60 * 60 * 1000);
        for (int i = 0; i < all.length(); i++) {
            if (all.getJSONObject(i).getString("id").equals(id)) was = all.getJSONObject(i).getLong("updatedAt");
        }
        s.load(new org.json.JSONObject().put("records", new org.json.JSONArray(all.toString()
                .replace("\"updatedAt\":" + was + ",", "\"updatedAt\":" + at + ",")
                .replace("\"updatedAt\":" + was + "}", "\"updatedAt\":" + at + "}")
                .replace("\"stamp\":" + was + ",", "\"stamp\":" + at + ",")
                .replace("\"stamp\":" + was + "}", "\"stamp\":" + at + "}"))).toString());
    }

    static String soon(Store s, long now) {
        StringBuilder out = new StringBuilder();
        for (UseSoon.Flag f : UseSoon.flagged(s, now)) {
            out.append(f.item.ingredient.name).append(' ').append(f.days).append(f.tooOld() ? "! " : " ");
        }
        return out.toString().trim();
    }

    static void useSoon() throws Exception {
        check(UseSoon.keepDays("palak") == 3 && UseSoon.keepDays("Coriander leaves") == 3, "leaves");
        check(UseSoon.keepDays("paneer") == 4 && UseSoon.keepDays("toned milk") == 4, "dairy");
        check(UseSoon.keepDays("tomatoes") == 6 && UseSoon.keepDays("capsicum") == 6, "vegetables");
        for (String keeps : new String[] {"onion", "potatoes", "garlic", "ghee", "cheese", "butter", "rice",
                "coriander powder", "tomato ketchup", "frozen peas", "peanut butter", "condensed milk"}) {
            check(UseSoon.keepDays(keeps) == 0, keeps + " keeps");
        }
        check(UseSoon.keepDays("spring onion") == 3 && UseSoon.keepDays("carrot") > 6, "longest name wins");

        long now = System.currentTimeMillis();
        Store s = new Store();
        Seed.apply(s);
        double[] days = {5.5, 7.2, 40, 2, 10};
        String[] have = {"200 g paneer", "4 tomato", "2 kg onion", "250 g spinach", "coriander"};
        for (int i = 0; i < have.length; i++) {
            Ingredient in = IngredientParser.parse(have[i]);
            s.savePantry("p" + i, i == 4 ? new Ingredient("coriander", 0, "") : in);
            backdate(s, "p" + i, now, days[i]);
        }
        check(soon(s, now).equals("paneer 5 tomato 7") || soon(s, now).equals("tomato 7 paneer 5"), soon(s, now));
        check(UseSoon.flagged(s, now).get(0).age().startsWith("about "), "said as an estimate");

        // recipes: both beats one, never egg, at most three
        recipeOf(s, "2 eggs\n100 g paneer\n2 tomato");
        List<UseSoon.Idea> ideas = UseSoon.recipes(s, UseSoon.flagged(s, now), 3);
        check(ideas.size() == 3 && ideas.get(0).recipe.id.equals("seed-bhurji"), "bhurji uses both");
        check(ideas.get(0).uses.equals(Arrays.asList("paneer", "tomato")), "uses " + ideas.get(0).uses);
        for (UseSoon.Idea i : UseSoon.recipes(s, UseSoon.flagged(s, now), 99)) {
            check(!i.recipe.ingredients.get(0).name.startsWith("egg"), "no egg dish");
        }

        // more bought today: old tomatoes are still there until as many as were old are used
        Shopping.addToPantry(s, IngredientParser.parseAll("6 tomato"));
        check(soon(s, now).contains("tomato 7"), "some are old " + soon(s, now));
        Shopping.adjust(s, stock(s, "tomato"), -4);
        check(!soon(s, now).contains("tomato"), "only new ones left " + soon(s, now));

        // "+" to put a count right does not make old food fresh; "−" to zero clears it
        Shopping.adjust(s, stock(s, "paneer"), 50);
        check(soon(s, now).equals("paneer 5"), "still old " + soon(s, now));
        Shopping.adjust(s, stock(s, "paneer"), -250);
        check(soon(s, now).isEmpty() && UseSoon.recipes(s, UseSoon.flagged(s, now), 3).isEmpty(), "used up");

        // far too old: say so, and do not cook it
        s.savePantry("curd", IngredientParser.parse("400 g curd"));
        backdate(s, "curd", now, 20);
        check(soon(s, now).equals("curd 20!"), soon(s, now));
        check(UseSoon.recipes(s, UseSoon.flagged(s, now), 3).isEmpty(), "nothing from old curd");
    }

    static void basket() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        plan(s, week, "D", recipeOf(s, "500 g atta\n3 onion\ncoriander"), 2);

        // tick moves it to At home, untick takes it back
        Basket.tick(s, week, line(s, week, "atta|g"));
        check(line(s, week, "atta|g") == null && stock(s, "atta").ingredient.qty == 1
                && stock(s, "atta").ingredient.unit.equals("kg"), "the kilo bought is at home");
        List<Basket.Got> got = Basket.ticked(s, week);
        check(got.size() == 1 && got.get(0).amount.equals("1 kg"), "listed " + got.size());
        Basket.untick(s, got.get(0));
        check(line(s, week, "atta|g").need == 500 && Basket.ticked(s, week).isEmpty(), "back on To buy");
        check(s.pantry().isEmpty(), "nothing left behind");
        Basket.tick(s, week, line(s, week, "atta|g"));
        check(stock(s, "atta").ingredient.qty == 1, "ticked again");

        // a bill for the same shopping replaces the tick's amount instead of adding to it
        check(Basket.justTicked(s, "atta"), "just ticked");
        Shopping.addToPantry(s, IngredientParser.parseAll("1 kg atta"));
        check(stock(s, "atta").ingredient.qty == 1000 || stock(s, "atta").ingredient.qty == 1,
                "bill replaces tick " + stock(s, "atta").ingredient.qty);
        check(s.pantry().size() == 1 && Basket.ticked(s, week).isEmpty(), "one entry, no untick left");
        Shopping.addToPantry(s, IngredientParser.parseAll("1 kg atta"));
        check(stock(s, "atta").ingredient.qty == 2000 || stock(s, "atta").ingredient.qty == 2, "a second purchase adds");

        // smaller bill than the tick
        Store t = new Store();
        t.savePantry("o", IngredientParser.parse("1 onion"));
        plan(t, week, "D", recipeOf(t, "4 onion"), 2);
        Basket.tick(t, week, line(t, week, "onion|"));
        check(stock(t, "onion").ingredient.qty == 6, "topped up with half a kilo, as onions");
        Shopping.addToPantry(t, IngredientParser.parseAll("2 onion"));
        check(stock(t, "onion").ingredient.qty == 3, "bill says two, not three " + stock(t, "onion").ingredient.qty);
        check(line(t, week, "onion|").need == 1, "the rest is back on To buy");
        Basket.tick(t, week, line(t, week, "onion|"));
        Basket.untick(t, Basket.ticked(t, week).get(0));
        check(stock(t, "onion").ingredient.qty == 3, "untick after a bill");

        // same shopping, different units
        Store u = new Store();
        plan(u, week, "D", recipeOf(u, "3 onion"), 2);
        Basket.tick(u, week, line(u, week, "onion|"));
        Shopping.addToPantry(u, IngredientParser.parseAll("1 kg onion"));
        double grams = 0;
        for (Item i : u.pantry()) {
            grams += i.ingredient.unit.equals("") ? i.ingredient.qty * 100
                    : Units.toBase(i.ingredient.qty, i.ingredient.unit);
        }
        check(Math.abs(grams - 1000) < 1e-6, "1 kg in all, not 1.3: " + grams);

        // no amount, and hand-added items
        Store v = new Store();
        plan(v, week, "D", recipeOf(v, "coriander"), 2);
        Basket.tick(v, week, line(v, week, "coriander|"));
        check(line(v, week, "coriander|") == null && !stock(v, "coriander").staple, "vague item is stock, not always");
        v.saveExtra("x", IngredientParser.parse("2 l milk"), false);
        Basket.tickExtra(v, v.extras().get(0));
        check(v.extras().get(0).done && stock(v, "milk").ingredient.qty == 2, "extra at home");
        for (Basket.Got g : Basket.ticked(v, week)) if (g.name.equals("milk")) Basket.untick(v, g);
        check(!v.extras().get(0).done && v.pantry().size() == 1, "extra back");
        Shopping.addToPantry(v, IngredientParser.parseAll("1 l milk"));
        check(!v.extras().get(0).done && v.extras().get(0).ingredient.qty == 1, "bill settles part of it");
        Shopping.addToPantry(v, IngredientParser.parseAll("1 l milk"));
        check(v.extras().get(0).done && Basket.ticked(v, week).size() == 1, "bill settles the rest");

        // cooking after a tick, then unticking, never goes below nothing
        Store w = new Store();
        PlanEntry meal = meal(w, week, recipeOf(w, "1 kg rice"), 2);
        Basket.tick(w, week, line(w, week, "rice|g"));
        Cooking.cook(w, meal);
        check(stock(w, "rice").usedUp(), "cooked it all");
        Basket.untick(w, Basket.ticked(w, week).get(0));
        check(w.pantry().isEmpty() || stock(w, "rice").ingredient.qty == 0, "no negative stock");
        Cooking.undo(w, meal.id);
        Basket.tick(w, week, line(w, week, "rice|g"));
        check(stock(w, "rice").ingredient.qty == 1, "tick again counts once " + stock(w, "rice").ingredient.qty);

        // old ticks and old ticked items, and the list expiring
        Store c = new Store();
        plan(c, week, "D", recipeOf(c, "3 tomato"), 2);
        c.setBought(week, "tomato|", 3, true);
        got = Basket.ticked(c, week);
        check(got.size() == 1 && got.get(0).name.equals("tomato"), "old tick listed");
        Basket.untick(c, got.get(0));
        check(!line(c, week, "tomato|").ticked, "old tick undone");
        Basket.tick(c, week, line(c, week, "tomato|"));
        age(c, 3);
        check(!Basket.justTicked(c, "tomato"), "too old to be the same shopping");
        Shopping.addToPantry(c, IngredientParser.parseAll("2 tomato"));
        check(stock(c, "tomato").ingredient.qty == 700, "so it adds " + stock(c, "tomato").ingredient.qty);
        age(c, 5);
        check(Basket.ticked(c, week).isEmpty(), "list expires");

        // the other phone sees the same thing
        Store a = new Store();
        plan(a, week, "D", recipeOf(a, "500 g atta"), 2);
        Basket.tick(a, week, line(a, week, "atta|g"));
        Store b = new Store();
        b.merge(a.toArray());
        check(line(b, week, "atta|g") == null && Basket.ticked(b, week).size() == 1, "synced tick");
        Basket.untick(b, Basket.ticked(b, week).get(0));
        a.merge(b.toArray());
        check(line(a, week, "atta|g").need == 500 && a.pantry().isEmpty(), "synced untick");
    }

    static void units() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        Household.setNames(s, "A", "B");
        String a = "person:1", b = "person:2";
        Recipe roti = s.recipe("seed-roti"), paratha = s.recipe("seed-paratha"), dal = s.recipe("seed-dal");
        check(Household.unit(roti) == Household.COUNT && Household.unit(paratha) == Household.COUNT, "counted");
        for (String id : new String[] {"dal", "rajma", "chole", "rice", "gobi", "bhurji", "khichdi", "curdrice"}) {
            check(Household.unit(s.recipe("seed-" + id)) == Household.KATORI, "katori " + id);
        }
        for (String id : new String[] {"poha", "upma", "chilla", "idli", "oats", "side-curd", "side-salad"}) {
            check(Household.unit(s.recipe("seed-" + id)) == Household.ROUGH, "rough " + id);
        }
        check(Household.amount(s, a, roti) == 3 && Household.amount(s, a, paratha) == 2
                && Household.amount(s, a, dal) == 2, "defaults are one serving");
        check(Household.cooks(1, roti).equals("0.25 cup atta"), "a roti " + Household.cooks(1, roti));
        check(Household.cooks(1, dal).equals("0.25 cup toor dal"), "a katori " + Household.cooks(1, dal));
        PlanEntry p = meal(s, week, "seed-roti", 2);
        check(Household.factor(s, p, roti) == 1, "defaults buy what two servings did");
        Household.setAmount(s, a, roti, 4);
        Household.setAmount(s, b, roti, 2);
        check(Math.abs(Household.factor(s, p, roti) - 1) < 1e-9, "4 and 2 rotis is the recipe");
        Household.setAmount(s, b, roti, 0);
        check(Household.amount(s, b, roti) == 0 && Math.abs(Household.factor(s, p, roti) - 4 / 6.0) < 1e-9, "none");
        // sizes saved by the last version, in servings, turn into the nearest amount
        double[] old = {0.5, 0.75, 1, 1.25, 1.5, 2};
        double[] rotis = {2, 2, 3, 4, 5, 6}, katoris = {1, 1.5, 2, 2.5, 3, 4}, rough = {0.75, 0.75, 1, 1, 1.5, 1.5};
        for (int i = 0; i < old.length; i++) {
            for (Recipe r : new Recipe[] {roti, dal, s.recipe("seed-poha")}) {
                Household.setAmount(s, a, r, old[i] * Household.perServing(r));
            }
            check(Household.amount(s, a, roti) == rotis[i], "rotis " + old[i] + " " + Household.amount(s, a, roti));
            check(Household.amount(s, a, dal) == katoris[i], "katoris " + old[i]);
            check(Household.amount(s, a, s.recipe("seed-poha")) == rough[i], "rough " + old[i]);
        }
        check(Household.say(1.5, dal).equals("1½") && Household.say(0.5, dal).equals("½")
                && Household.say(2, dal).equals("2"), "halves");
        check(Household.unitWord(1, roti).equals("roti") && Household.unitWord(3, paratha).equals("parathas")
                && Household.unitWord(1.5, dal).equals("katoris"), "words");
    }

    static void nextMeal() throws Exception {
        String today = "2026-12-22", tomorrow = "2026-12-23";
        Store s = new Store();
        Seed.apply(s);
        check(next(s, today, 7).equals(today + " B"), "breakfast first");
        check(next(s, today, 11).equals(today + " L"), "breakfast over at eleven");
        check(next(s, today, 16).equals(today + " D"), "lunch over at four");
        check(next(s, today, 22).equals(today + " D"), "dinner until eleven");
        check(next(s, today, 23).equals(tomorrow + " B"), "then tomorrow");

        PlanEntry poha = dish(s, today, "B", "seed-poha"), dal = dish(s, today, "L", "seed-dal"),
                rice = dish(s, today, "L", "seed-rice"), curd = dish(s, today, "L", "seed-side-curd");
        check(s.recipe("seed-side-curd").underSides() && !s.recipe("seed-rice").underSides(), "sample dishes");
        Cooking.cook(s, poha);
        check(next(s, today, 7).equals(today + " L"), "cooked breakfast is done");
        Cooking.cook(s, dal);
        check(next(s, today, 12).equals(today + " L"), "rice still to cook");
        Cooking.cook(s, rice);
        check(next(s, today, 12).equals(today + " D"), "a side left over does not hold the meal");
        Cooking.undo(s, rice.id);
        check(next(s, today, 12).equals(today + " L"), "undone, so it is next again");

        PlanEntry typed = dish(s, today, "D", "");
        typed.title = "Leftovers";
        s.savePlan(typed);
        check(next(s, today, 18).equals(today + " D"), "a typed dish ends with its hour");
        PlanEntry salad = dish(s, tomorrow, "B", "seed-side-curd");
        Cooking.cook(s, salad);
        check(NextMeal.cooked(s, s.plan(tomorrow, tomorrow), "B"), "a meal of only sides");
    }

    private static String next(Store s, String today, int hour) {
        NextMeal n = NextMeal.of(s, today, hour);
        return n.date + " " + n.meal;
    }

    private static PlanEntry dish(Store s, String date, String meal, String recipe) throws Exception {
        PlanEntry p = new PlanEntry();
        p.date = date;
        p.meal = meal;
        p.recipeId = recipe;
        s.savePlan(p);
        return p;
    }

    static void removingAndSnacks() throws Exception {
        String today = "2026-12-22", week = "2026-12-21";
        Store mine = new Store();
        Seed.apply(mine);
        PlanEntry rice = dish(mine, today, "L", "seed-rice");
        int recipes = mine.recipes().size(), withRice = GroceryPlanner.build(mine, week).size();
        check(withRice > 0, "a dish asks for groceries");
        Store other = new Store();
        other.merge(mine.toArray());

        mine.delete(rice.id);
        check(mine.plan(today, today).isEmpty() && GroceryPlanner.build(mine, week).isEmpty(), "removed, so nothing to buy");
        check(mine.recipes().size() == recipes, "the recipe stays");
        other.merge(mine.toArray());
        check(other.plan(today, today).isEmpty(), "the other phone loses it too");

        mine.savePlan(rice);
        check(mine.plan(today, today).size() == 1 && GroceryPlanner.build(mine, week).size() == withRice, "undo");
        other.merge(mine.toArray());
        check(other.plan(today, today).size() == 1, "undo reaches the other phone");

        mine.delete(rice.id);
        PlanEntry snack = dish(mine, today, "S", "seed-rice");
        check(GroceryPlanner.build(mine, week).size() == withRice, "a snack is bought for");
        check(next(mine, today, 7).equals(today + " B") && next(mine, today, 23).equals("2026-12-23 B"),
                "a snack is never the next meal");
        Cooking.cook(mine, snack);
        check(Cooking.isCooked(mine, snack.id), "a snack can be ticked");
        other.merge(mine.toArray());
        check(other.plan(today, today).get(0).meal.equals("S"), "snack syncs");
    }

    static void leftovers() throws Exception {
        String thu = "2026-12-24", fri = "2026-12-25", week = "2026-12-21", next = "2026-12-28";
        Store s = new Store();
        Seed.apply(s);
        PlanEntry rajma = dish(s, thu, "D", "seed-rajma");
        List<Leftovers.Slot> slots = Leftovers.slots(s, rajma, thu);
        check(slots.size() == 6 && slots.get(0).date.equals(fri) && slots.get(0).meal.equals("L")
                && slots.get(1).meal.equals("B"), "tomorrow's lunch first");
        check(Leftovers.slots(s, rajma, "2026-12-27").isEmpty(), "too late for leftovers");
        double before = 0, after = 0;
        for (GroceryPlanner.Line l : GroceryPlanner.build(s, week)) before += l.need;
        PlanEntry extra = Leftovers.add(s, rajma, fri, "L");
        for (GroceryPlanner.Line l : GroceryPlanner.build(s, week)) after += l.need;
        check(before > 0 && before == after, "leftovers buy nothing");
        check(Leftovers.slots(s, rajma, thu).size() == 5 && Leftovers.slots(s, extra, thu).isEmpty(), "once per meal");
        check(Leftovers.line(s, extra).equals("Leftovers from Thu dinner")
                && Leftovers.line(s, rajma).equals("Extra for Fri lunch"), "where from and where to");
        check(Soak.on(s, thu).isEmpty() && Soak.on(s, "2026-12-23").size() == 1, "soaked once");
        check(Glance.of(s, fri, 12).dishes.equals(extra.title) && extra.title.endsWith(" (leftovers)"), "on the widget");
        check(!Nutrition.report(s, extra, s.recipe("seed-rajma"), "lunch", "").contains("Without"), "nutrition");

        // Another phone, and one whose app reads only the fields it knows: a plain typed dish.
        Store other = new Store();
        other.merge(s.toArray());
        PlanEntry there = other.plan(fri, fri).get(0);
        check(there.isLeftovers() && there.leftoverOf.equals(rajma.id) && there.onPlate().equals("seed-rajma"), "syncs");
        check(there.recipeId.isEmpty() && !there.title.isEmpty(), "an older app sees a typed dish");

        s.savePantry(null, new Ingredient("rajma", 1000, "g"));
        check(next(s, fri, 12).equals(fri + " L"), "leftovers are the next meal");
        check(Cooking.cook(s, extra).taken.isEmpty() && stock(s, "rajma").ingredient.qty == 1000, "no stock used");
        check(Cooking.isCooked(s, extra.id) && next(s, fri, 12).equals(fri + " D"), "eaten, so done");
        Cooking.undo(s, extra.id);

        check(s.copyWeek(week, next) == 2, "both copied");
        PlanEntry copy = s.plan("2027-01-01", "2027-01-01").get(0);
        check(copy.leftoverOf.equals(s.plan("2026-12-31", "2026-12-31").get(0).id), "copied leftovers follow the copy");
        Store alone = new Store();
        Seed.apply(alone);
        Leftovers.add(alone, dish(alone, "2026-12-20", "D", "seed-dal"), week, "L");
        check(alone.copyWeek(week, next) == 0, "no leftovers without the dish");

        List<PlanEntry> gone = java.util.Collections.singletonList(rajma);
        check(Leftovers.removedWith(s, gone).size() == 1, "never cooked, nothing left over");
        Cooking.cook(s, rajma);
        check(Leftovers.removedWith(s, gone).isEmpty(), "cooked, so the extra stays");
        s.delete(extra.id);
        other.merge(s.toArray());
        check(other.plan(fri, fri).isEmpty() && other.plan(thu, thu).size() == 1, "deleted on its own");
        PlanEntry out = dish(s, thu, "L", "");
        out.title = "Eating out or ordering in";
        check(Leftovers.slots(s, out, thu).isEmpty(), "not for eating out");
    }

    static void demo() throws Exception {
        for (String today : new String[] {"2026-12-21", "2026-12-23", "2026-12-27"}) {
            Store d = Demo.sample(today);
            String week = Dates.weekStart(today);
            check(Household.people(d).size() == 2 && d.plan(today, today).size() == 6, "sample day " + today);
            check(!GroceryPlanner.build(d, week).isEmpty() && d.extras().size() == 1, "something to buy");
            check(Basket.ticked(d, week).size() == 2, "something ticked " + Basket.ticked(d, week).size());
            check(!d.recipe("seed-dal").video.isEmpty() && !d.recipe("seed-dal").reel.isEmpty(), "videos");
            check(Household.hunger(d, today, "D", Demo.FIRST) == Household.HUNGRY, "hungry dinner");
        }
    }

    static void hunger() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        Household.setNames(s, "A", "B");
        String a = "person:1", b = "person:2";
        Recipe roti = s.recipe("seed-roti"), dal = s.recipe("seed-dal"), poha = s.recipe("seed-poha");
        PlanEntry r = meal(s, week, roti.id, 2), d = meal(s, week, dal.id, 2);
        check(Household.hunger(s, week, "L", a) == Household.USUAL, "usual without a tap");
        Household.setHunger(s, week, "L", a, Household.LIGHT);
        check(Household.plate(s, r, a, roti) == 2 && Household.plate(s, d, a, dal) == 1.5, "light scales the plate");
        check(Household.plate(s, r, b, roti) == 3, "only that person");
        check(Math.abs(Household.factor(s, r, roti) - 5 / 6.0) < 1e-9, "shopping follows");
        Household.setHunger(s, week, "L", a, Household.HUNGRY);
        check(Household.plate(s, r, a, roti) == 4 && Household.plate(s, d, a, dal) == 2.5, "very hungry");
        check(Household.servings(s, meal(s, week, poha.id, 2), a, poha) == 1.25, "rough dishes scale too");
        Household.setPlate(s, r, a, roti, 6);
        check(Household.plate(s, r, a, roti) == 6 && Household.amount(s, a, roti) == 3, "by hand: this meal only");
        check(Household.plate(s, d, a, dal) == 2.5, "other dishes still scale");
        Household.setHunger(s, week, "L", a, Household.USUAL);
        check(Household.plate(s, r, a, roti) == 3, "a new level clears the exact amount");
        Household.setPlate(s, r, a, roti, 4);
        check(Household.amount(s, a, roti) == 4, "on a usual day a change becomes the usual");
        for (double usual : new double[] {1, 2, 3, 4}) {
            Household.setAmount(s, b, roti, usual);
            Household.setHunger(s, week, "L", b, Household.LIGHT);
            check(Household.plate(s, r, b, roti) <= usual, "light is never more");
            Household.setHunger(s, week, "L", b, Household.HUNGRY);
            check(Household.plate(s, r, b, roti) >= usual, "hungry is never less");
        }
        Store c = new Store();
        c.merge(s.toArray());
        check(Household.hunger(c, week, "L", b) == Household.HUNGRY, "synced hunger");
    }

    static void household() throws Exception {
        String week = "2026-12-21";
        Store s = new Store();
        String dal = recipeOf(s, "200 g dal");
        PlanEntry dinner = meal(s, week, dal, 2);
        check(Household.people(s).isEmpty() && line(s, week, "dal|g").need == 200, "no names, as before");
        Household.setNames(s, "A", "");
        check(Household.people(s).isEmpty(), "one name is not a household");
        Household.setNames(s, "A", "B");
        List<Household.Person> two = Household.people(s);
        check(two.size() == 2 && line(s, week, "dal|g").need == 200, "regular portions match two servings");
        Recipe r = s.recipe(dal);
        check(Household.unit(r) == Household.ROUGH && Household.amount(s, two.get(0).id, r) == 1, "unnamed dish is rough");
        Household.setAmount(s, two.get(0).id, r, 1.5);
        check(line(s, week, "dal|g").need == 250, "bigger portion " + line(s, week, "dal|g").need);
        Household.setEaters(s, week, "L", two.get(1).id);
        check(line(s, week, "dal|g").need == 100, "only the second eats");
        Household.setEaters(s, week, "L", two.get(0).id);
        check(line(s, week, "dal|g").need == 150, "only the first eats");
        Household.setEaters(s, week, "L", Household.NOBODY);
        check(line(s, week, "dal|g") == null, "eating out, nothing to buy");
        s.savePantry("d", IngredientParser.parse("1 kg dal"));
        Cooking.cook(s, dinner);
        check(!Cooking.isCooked(s, dinner.id) && stock(s, "dal").ingredient.qty == 1, "nothing to cook");
        Household.setEaters(s, week, "L", "");
        Cooking.cook(s, dinner);
        check(stock(s, "dal").ingredient.qty == 0.75, "cooked both portions " + stock(s, "dal").ingredient.qty);
        check(Household.say(0.75, r).equals("less") && Household.say(1, r).equals("same"), "rough words");

        Store g = new Store();
        Household.setNames(g, "A", "B");
        meal(g, week, recipeOf(g, "200 g dal"), 6);
        check(line(g, week, "dal|g").need == 600, "guests: the chosen servings win");

        Store b = new Store();
        b.merge(s.toArray());
        check(Household.people(b).size() == 2 && Household.amount(b, two.get(0).id, b.recipe(dal)) == 1.5, "synced");
    }

    static void soaking() throws Exception {
        Store s = new Store();
        Seed.apply(s);
        String tue = "2026-12-22";
        plan(s, tue, "L", "seed-rajma", 2);
        plan(s, tue, "D", "seed-chole", 2);
        plan(s, tue, "B", "seed-oats", 2);
        plan(s, tue, "D", "seed-dal", 2);
        plan(s, tue, "D", "seed-khichdi", 2);
        List<Soak.Need> monday = Soak.on(s, "2026-12-21");
        check(Soak.title(monday).equals("Soak rajma and chickpeas"), "soak: " + Soak.title(monday));
        check(Soak.detail(monday).equals("For tomorrow's lunch: Rajma\nFor tomorrow's dinner: Chole"),
                "soak detail: " + Soak.detail(monday));
        check(Soak.on(s, tue).isEmpty() && Soak.on(s, "2026-12-20").isEmpty(), "only the evening before");
        check("2026-12-21".equals(Soak.nextNight(s, "2026-12-10")), "next night");
        check(Soak.nextNight(s, "2026-12-22") == null, "nothing after");

        // Typed dishes, spices named after a pulse, and split dals.
        PlanEntry typed = new PlanEntry();
        typed.date = "2026-12-24"; typed.meal = "B"; typed.title = "Sprouts chaat";
        s.savePlan(typed);
        check(Soak.list(Soak.on(s, "2026-12-22")).equals("moong for sprouts"), "sprouts two evenings before");
        check(Soak.on(s, "2026-12-23").isEmpty(), "not the evening before for sprouts");
        check(Soak.detail(Soak.on(s, "2026-12-22")).equals("For Thursday's breakfast: Sprouts chaat"), "weekday");
        String kala = recipeOf(s, "1 cup kala chana\n1 tbsp chana masala\n2 tbsp besan");
        plan(s, "2026-12-26", "L", kala, 2);
        check(Soak.list(Soak.on(s, "2026-12-25")).equals("kala chana"), "kala: " + Soak.list(Soak.on(s, "2026-12-25")));
        String split = recipeOf(s, "1 cup chana dal\n1 tbsp chole masala\n1 can chickpeas canned\n0.5 cup moong dal");
        plan(s, "2026-12-28", "L", split, 2);
        check(Soak.on(s, "2026-12-27").isEmpty(), "dals, spices and tins need none: " + Soak.list(Soak.on(s, "2026-12-27")));
        for (String title : new String[] {"Dal makhani", "Chole bhature", "Rajma chawal", "Chana dal", "Eating out"}) {
            PlanEntry e = new PlanEntry();
            e.date = "2026-12-30"; e.meal = "D"; e.title = title;
            s.savePlan(e);
        }
        String night = Soak.list(Soak.on(s, "2026-12-29"));
        check(night.equals("whole urad, chickpeas and rajma"), "typed titles: " + night);

        // Cooked already, or nobody eating: no reminder.
        for (PlanEntry e : s.plan(tue, tue)) if (e.recipeId.equals("seed-rajma")) Cooking.cook(s, e);
        check(Soak.list(Soak.on(s, "2026-12-21")).equals("chickpeas"), "cooked needs none");
        Household.setNames(s, "A", "B");
        Household.setEaters(s, tue, "D", Household.NOBODY);
        check(Soak.on(s, "2026-12-21").isEmpty(), "nobody at home");

        // The widget: next meal with its sides, and tonight's soaking.
        Store w = new Store();
        Seed.apply(w);
        plan(w, "2026-12-21", "D", "seed-dal", 2);
        plan(w, "2026-12-21", "D", "seed-side-curd", 2);
        plan(w, "2026-12-22", "L", "seed-rajma", 2);
        Glance g = Glance.of(w, "2026-12-21", 18);
        check(g.when.equals("Dinner today") && g.dishes.equals("Dal tadka\nwith Curd")
                && g.soak.equals("Tonight: soak rajma"), "glance: " + g.when + " / " + g.dishes + " / " + g.soak);
        g = Glance.of(w, "2026-12-21", 23);
        check(g.when.equals("Breakfast tomorrow") && g.dishes.equals("Nothing planned yet"),
                "glance late: " + g.when + " / " + g.dishes);
    }

    static void nutrition() throws Exception {
        Store s = new Store();
        Seed.apply(s);
        Nutrition.Result dal = Nutrition.serving(s.recipe("seed-dal"));
        check(dal.known() && dal.left.isEmpty() && dal.kcal > 400 && dal.kcal < 500, "dal " + dal.say() + dal.left);
        for (Recipe r : s.recipes()) {
            Nutrition.Result n = Nutrition.of(r);
            check(n.left.isEmpty(), r.name + " not counted: " + n.left);
            check(n.known() || r.name.equals("Fruit"), "no estimate for " + r.name);
        }
        // 100 g of raw rice is the table's figure; a cup of poha flakes weighs far less than one of rice.
        Recipe r = new Recipe();
        r.name = "t";
        r.servings = 1;
        r.ingredients = IngredientParser.parseAll("100 g rice\nsalt\n2 sprigs tamarind");
        Nutrition.Result n = Nutrition.of(r);
        check(Math.abs(n.kcal - 365) < 0.01 && n.left.size() == 1, "rice " + n.kcal + n.left);
        r.ingredients = IngredientParser.parseAll("1 cup poha\n200 ml coconut milk\n2 red onion");
        n = Nutrition.of(r);
        check(Math.abs(n.kcal - (365 * 0.8 + 40 * 2)) < 0.01 && n.left.toString().equals("[coconut milk]"),
                "mixed " + n.kcal + n.left);

        Household.setNames(s, "A", "B");
        plan(s, "2026-12-21", "L", "seed-dal", 2);
        plan(s, "2026-12-21", "L", "seed-roti", 2);
        PlanEntry dish = null;
        for (PlanEntry e : s.plan("2026-12-21", "2026-12-21")) if (e.recipeId.equals("seed-dal")) dish = e;
        Recipe d = s.recipe("seed-dal");
        String report = Nutrition.report(s, dish, d, "lunch", "person:1");
        check(report.startsWith("You, 2 katoris\n") && report.contains("\n\nB, 2 katoris\n")
                && report.contains("All of lunch\nYou: ") && report.endsWith(Nutrition.NOTE), report);
        Nutrition.Result mine = Nutrition.usual(s, d, "person:1");
        check(mine.energy() == 450 && Math.round(mine.protein) == 24, "usual " + mine.say());
        check(Nutrition.portionName(s, d, "person:1").equals("Your usual portion, 2 katoris")
                && Nutrition.portionName(s, d, "shared").equals("One serving"), "portion name");
        Recipe roti = s.recipe("seed-roti");
        Household.setAmount(s, "person:2", roti, 2);
        check(Nutrition.usual(s, roti, "person:2").kcal < Nutrition.usual(s, roti, "person:1").kcal, "own portion");
        check(Math.abs(Nutrition.usual(s, roti, "shared").kcal - Nutrition.serving(roti).kcal) < 0.01, "shared device");
        String about = Nutrition.about(s, roti, "person:1");
        check(about.startsWith("You, 3 rotis\n") && about.contains("\n\nB, 2 rotis\n")
                && about.contains("One serving\n") && about.endsWith(Nutrition.NOTE), about);
        // One person's two katoris are one serving of the recipe.
        check(Math.abs(Nutrition.portion(s, dish, "person:1", d).kcal - dal.kcal) < 0.01, "portion");
    }

    /** Shop amounts, and basics that stay off the list until marked low. */
    static void buying() throws Exception {
        String[][] shop = {{"garlic", "clove", "20", "100 g"}, {"peas", "cup", "0.75", "250 g"},
                {"coriander", "", "0", "1 bunch"}, {"coriander", "cup", "0.5", "1 bunch"},
                {"curry leaves", "", "30", "1 bunch"}, {"ginger", "inch", "5", "100 g"},
                {"green chilli", "", "12", "100 g"}, {"onion", "", "19", "2 kg"}, {"carrot", "", "3", "250 g"},
                {"cauliflower", "", "1", "1"}, {"lemon", "", "3", "3"}, {"banana", "", "2", "6"},
                {"bread", "slice", "8", "1 packet"}, {"milk", "ml", "1200", "1.5 L"}, {"curd", "g", "90", "400 g"},
                {"toor dal", "cup", "2", "500 g"}, {"rice", "cup", "3", "1 kg"}, {"paneer", "g", "250", "400 g"},
                {"roti", "", "4", "4"}};
        for (String[] c : shop) {
            Ingredient b = Buy.amount(c[0], c[1], Double.parseDouble(c[2]));
            check(Units.format(b.qty, b.unit).equals(c[3]), "shop " + c[0] + " " + Units.format(b.qty, b.unit));
        }

        String week = "2026-12-21";
        Store s = new Store();
        plan(s, week, "D", recipeOf(s, "1 tsp salt\n2 tbsp oil\n1 tsp turmeric powder\n2 tomato"), 2);
        check(line(s, week, "oil|tsp") == null && line(s, week, "salt|tsp") == null
                && line(s, week, "tomato|") != null, "basics stay off");
        check(GroceryPlanner.assumed(s, week).size() == 3, "and are listed apart");
        Staples.set(s, "oil", true);
        GroceryPlanner.Line oil = line(s, week, "oil|tsp");
        check(oil != null && oil.low && oil.amount().equals("1 L"), "low oil is bought by the bottle");
        check(GroceryPlanner.assumed(s, week).size() == 2, "not both places");
        Staples.set(s, "sugar", true);
        check(line(s, week, "sugar|") != null && line(s, week, "sugar|").amount().equals("1 kg"),
                "low basic no dish uses");
        Basket.tick(s, week, line(s, week, "oil|tsp"));
        check(line(s, week, "oil|tsp") == null && !Staples.low(s, "oil"), "bought, no longer low");
        Basket.untick(s, Basket.ticked(s, week).get(0));
        check(Staples.low(s, "oil") && line(s, week, "oil|tsp") != null, "untick puts it back");
        Shopping.addToPantry(s, IngredientParser.parseAll("1 l oil"));
        check(!Staples.low(s, "oil"), "a bill clears it");
        Store other = new Store();
        other.merge(s.toArray());
        check(Staples.low(other, "sugar") && !Staples.low(other, "oil"), "low marks sync");
    }

    static void changelog() throws Exception {
        List<Changelog.Release> all = Changelog.read("# 0.5.2 2026-12-23\n- two\n- also two\n# 0.5.1 2026-12-22\n- one\n");
        check(all.size() == 2 && all.get(0).version.equals("0.5.2") && all.get(0).changes.size() == 2
                && all.get(1).day.equals("2026-12-22"), "what's new read");
        check(Changelog.read("").isEmpty() && Changelog.read("- stray").isEmpty(), "nothing to read");
    }

    static void shops() {
        check(Shops.ALL[0].url("toor dal").equals("https://www.zepto.com/search?query=toor%20dal"), "zepto link");
        check(Shops.ALL[1].url("paneer").equals("https://blinkit.com/s/?q=paneer"), "blinkit link");
        check(Shops.ALL[2].url("a&b").equals("https://www.swiggy.com/instamart/search?custom_back=true&query=a%26b"),
                "instamart link");
        check(Shops.ALL[2].appUrl("milk").equals("swiggy://stores/instamart/search?custom_back=true&query=milk"),
                "instamart app link");
        check(Shops.ALL[3].url(" green chilli ").equals(
                "https://www.amazon.in/tez/browse/search?qcbrand=qqfsWw9RkO&searchKeyword=green%20chilli"), "now link");
        check(Shops.ALL[0].appUrl("milk").equals(Shops.ALL[0].url("milk")), "zepto app link");
        check(Shops.picked("").size() == 4 && Shops.picked("nothing").size() == 4, "all until picked");
        List<Shops.Shop> two = Shops.picked("amazon,zepto");
        check(two.size() == 2 && two.get(0).id.equals("zepto") && two.get(1).id.equals("amazon"), "picked in order");

        Walk w = Walk.from("zepto", Arrays.asList("capsicum", "carrot", "toor dal"), "carrot");
        check(w.item().equals("carrot") && w.items.size() == 2 && w.more(), "walk starts at the item tapped");
        check(w.title().equals("Next: toor dal"), "walk title");
        check(w.text("Zepto").equals("1 of 2: carrot. Add it in Zepto, then tap Next."), "walk text");
        Walk back = Walk.load(w.save());
        check(back != null && back.shop.equals("zepto") && back.item().equals("carrot"), "walk saved");
        check(back.next().item().equals("toor dal") && !back.next().more(), "walk moves on");
        check(back.next().next().item().equals("toor dal"), "walk stops at the end");
        check(Walk.load(null) == null && Walk.load("zepto\nx\ny") == null && Walk.load("zepto\n5\ny") == null,
                "walk rubbish");
        check(!Walk.from("zepto", Arrays.asList("a"), "b").more(), "walk of one unknown item");
    }

    static void bill() {
        ZeptoOrder.Bill b = ZeptoOrder.bill("Cart preview\n\nItem total: ₹1,108.50\n- **Handling fee:** Rs. 5\r\n"
                + "discount: -₹20\nCoupon: ₹-15\nDelivery fee: FREE\nSmall cart fee: ₹20 ₹0\n"
                + "1. Milk - ₹72\nArrives by 10:30: ₹5\n**To pay: ₹1,078.50**\nSee https://zepto.example/a");
        StringBuilder s = new StringBuilder();
        for (String[] l : b.lines) s.append(l[0]).append('=').append(l[1]).append(';');
        check(s.toString().equals("Item total=₹1,108.50;Handling fee=₹5;Discount=−₹20;Coupon=−₹15;"
                + "To pay=₹1,078.50;"), "bill lines: " + s);
        check(b.rest.equals(java.util.Arrays.asList("Cart preview", "Delivery fee: FREE", "Small cart fee: ₹20 ₹0",
                "1. Milk - ₹72", "Arrives by 10:30: ₹5", "See https://zepto.example/a")), "the rest: " + b.rest);
        ZeptoOrder.Bill none = ZeptoOrder.bill("");
        check(none.lines.isEmpty() && none.rest.isEmpty(), "no words, no bill");
    }

    static void atHome() throws Exception {
        Store store = new Store();
        Shopping.addToPantry(store, IngredientParser.parseAll("500 g paneer\n2 onion"));
        store.savePantry(null, IngredientParser.parse("ginger"));
        java.util.List<Item> pantry = store.pantry();
        check(AtHome.of(store, IngredientParser.parse("200 g paneer"), pantry).state == AtHome.State.HAVE, "enough");
        AtHome.Mark some = AtHome.of(store, IngredientParser.parse("1 kg paneer"), pantry);
        check(some.state == AtHome.State.SOME && some.held.equals("500 g"), "not enough says how much there is");
        check(AtHome.of(store, IngredientParser.parse("1 onion"), pantry).state == AtHome.State.HAVE, "counted");
        check(AtHome.of(store, IngredientParser.parse("2 tomato"), pantry).state == AtHome.State.MISSING, "none");
        check(AtHome.of(store, IngredientParser.parse("ginger"), pantry).state == AtHome.State.HAVE, "no amount");
        check(AtHome.of(store, IngredientParser.parse("1 tsp turmeric powder"), pantry).state == AtHome.State.BASIC,
                "a basic is taken to be there");
        Staples.set(store, "turmeric powder", true);
        check(AtHome.of(store, IngredientParser.parse("1 tsp turmeric powder"), pantry).state == AtHome.State.LOW,
                "unless it was marked low");
    }

    static void targets() throws Exception {
        long now = System.currentTimeMillis();
        String today = "2026-12-25";
        Targets.Me me = new Targets.Me();
        Health h = new Health();
        check(Targets.of(me, h, today, now) == null, "no weight, no target");
        me.weight = 70;
        me.weightAt = now;
        Targets.Target rough = Targets.of(me, h, today, now);
        check(rough.kcal == 2120 && rough.protein == 85, "weight alone: " + rough.kcal + " " + rough.protein);
        me.height = 175;
        me.age = 30;
        me.sex = "m";
        // 10*70 + 6.25*175 - 150 + 5 = 1648.75, times 1.375
        check(Targets.of(me, h, today, now).kcal == 2270, "formula: " + Targets.of(me, h, today, now).kcal);
        h.latest.put("bmr", new Health.Reading(1700, 0, now));
        for (int i = 1; i <= 7; i++) h.day(Dates.plusDays(today, -i), "steps", 8000);
        // 1700*1.2 + 5000*70*0.0004 = 2180
        check(Targets.of(me, h, today, now).kcal == 2180, "watch and steps: " + Targets.of(me, h, today, now).kcal);
        me.goal = Targets.LOSE;
        Targets.Target lose = Targets.of(me, h, today, now);
        check(lose.kcal == 1780 && lose.protein == 110, "losing: " + lose.kcal + " " + lose.protein);
        h.latest.put("bmr", new Health.Reading(2400, 0, now));
        h.days.clear();
        me.activity = Targets.LOW;
        check(Targets.of(me, h, today, now).kcal == 2480, "never below rest: " + Targets.of(me, h, today, now).kcal);
        h.latest.put("weight", new Health.Reading(80, 0, now + 1000));
        check(Targets.weight(me, h) == 80, "a newer watch weight wins");
        h.latest.put("weight", new Health.Reading(80, 0, now - 1000));
        check(Targets.weight(me, h) == 70, "a newer typed weight wins");
        Health.Workout w = new Health.Workout();
        w.name = "running";
        w.minutes = 30;
        w.kcal = 300;
        w.start = now;
        h.workouts.add(w);
        h.day(today, "sleep", 400);
        Health back = Health.load(h.save());
        check(back.workouts.get(0).name.equals("running") && back.on(today, "sleep") == 400
                && back.latest.get("weight").value == 80, "kept and read back");
        check(Health.load("rubbish").empty() && Targets.Me.load(me.save()).goal.equals(Targets.LOSE), "loads");
        Store store = new Store();
        Seed.apply(store);
        PlanEntry p = new PlanEntry();
        p.date = today;
        p.meal = "L";
        p.recipeId = "seed-dal";
        store.savePlan(p);
        PlanEntry typed = new PlanEntry();
        typed.date = today;
        typed.meal = "S";
        typed.title = "Chai";
        store.savePlan(typed);
        Targets.Planned planned = Targets.planned(store, today, "");
        check(planned.dishes == 1 && planned.uncounted == 1 && planned.kcal > 0 && planned.protein > 0, "planned");
        Household.setNames(store, "Asha", "Ravi");
        Household.setEaters(store, today, "L", "person:2");
        check(Targets.planned(store, today, "person:1").dishes == 0, "not eating it");
        check(Targets.planned(store, today, "person:2").dishes == 1, "eating it");
    }

    private static String found(Store store, String query) {
        StringBuilder out = new StringBuilder();
        for (Recipe r : Find.search(store.recipes(), query, null)) out.append(r.name).append(';');
        return out.toString();
    }

    static void find() throws Exception {
        Store store = new Store();
        Seed.apply(store);
        MoreRecipes.add(store);
        check(Find.search(store.recipes(), "  ", null).size() == store.recipes().size(), "nothing typed, all");
        check(found(store, "gobhi").startsWith("Aloo gobi;"), "Hindi spelt differently");
        check(found(store, "cauliflower").startsWith("Aloo gobi;"), "English for gobi");
        check(found(store, "alu").equals(found(store, "aloo")), "one word, two spellings");
        check(found(store, "chhole").contains("Chole;") && found(store, "dahi").contains("Curd;"), "other names");
        check(found(store, "lady finger").equals("Bhindi;"), "two words for one thing");
        check(found(store, "panner").contains("Paneer bhurji;"), "a common slip");
        check(found(store, "sandwhich").contains("Paneer sandwich;"), "swapped letters");
        check(found(store, "psta").contains("pasta;"), "a letter left out");
        check(!found(store, "chai").contains("chaat"), "a short word is not taken for another");
        check(found(store, "pan").contains("Paneer"), "as it is typed");
        check(found(store, "p").contains("Poha;"), "from the first letter");
        check(found(store, "rajma").startsWith("Rajma;"), "the name that is the word comes first");
        check(found(store, "paneer butter").startsWith("Paneer butter masala;"), "every word");
        check(found(store, "masoor").contains("Kali masoor dal;"), "by ingredient");
        check(found(store, "xylophone").isEmpty(), "nothing");
    }

    static void notes() throws Exception {
        Store mine = new Store(), other = new Store();
        Seed.apply(mine);
        String day = "2027-01-04";
        check(Notes.get(mine, day, "B").isEmpty(), "no note at first");
        Notes.set(mine, day, "B", "  Less spicy  ");
        Notes.set(mine, day, "S", "With chai");
        check(Notes.get(mine, day, "B").equals("Less spicy"), "kept, trimmed");
        check(Notes.get(mine, day, "L").isEmpty() && Notes.get(mine, "2027-01-05", "B").isEmpty(), "one meal only");
        // an older phone keeps records it knows nothing of, and its changes to the meal leave them be
        other.load(mine.save());
        Household.setEaters(other, day, "B", Household.NOBODY);
        mine.merge(other.toArray());
        check(Notes.get(mine, day, "B").equals("Less spicy"), "a change to the meal keeps the note");
        check(Notes.get(other, day, "S").equals("With chai"), "the note syncs");
        Notes.set(mine, day, "B", "");
        other.merge(mine.toArray());
        check(Notes.get(other, day, "B").isEmpty(), "removal syncs");
        Notes.set(other, day, "B", "Again");
        mine.merge(other.toArray());
        check(Notes.get(mine, day, "B").equals("Again"), "written again after removal");
        StringBuilder long_ = new StringBuilder();
        for (int i = 0; i < 500; i++) long_.append('a');
        Notes.set(mine, day, "D", long_.toString());
        check(Notes.get(mine, day, "D").length() == Notes.LONGEST, "not too long");
    }

    public static void main(String[] args) throws Exception {
        find();
        notes();
        targets();
        atHome();
        household();
        units();
        hunger();
        demo();
        wrist();
<<<<<<< HEAD
=======
        watchUpdates();
>>>>>>> main
        basket();
        nextMeal();
        removingAndSnacks();
        leftovers();
        // parser
        Ingredient i = IngredientParser.parse("200g paneer");
        check(i.qty == 200 && i.unit.equals("g") && i.name.equals("paneer"), "200g");
        i = IngredientParser.parse("1/2 tsp turmeric powder");
        check(i.qty == 0.5 && i.unit.equals("tsp") && i.name.equals("turmeric powder"), "fraction");
        i = IngredientParser.parse("1 1/2 cups of rice");
        check(i.qty == 1.5 && i.unit.equals("cup") && i.name.equals("rice"), "mixed number");
        i = IngredientParser.parse("2 onion");
        check(i.qty == 2 && i.unit.equals("") && i.name.equals("onion"), "count");
        i = IngredientParser.parse("salt to taste");
        check(i.qty == 0 && i.name.equals("salt"), "to taste");
        check(IngredientParser.parse("2 cloves").name.equals("cloves"), "spice cloves");
        check(IngredientParser.parse("   ") == null, "blank");
        check(IngredientParser.parse("7up").name.equals("up") || IngredientParser.parse("7up") != null, "no crash");

        // dates
        check(Dates.weekStart("2026-12-22").equals("2026-12-21"), "Tue -> Mon");
        check(Dates.weekStart("2026-12-27").equals("2026-12-21"), "Sun -> Mon");
        check(Dates.weekStart("2026-12-21").equals("2026-12-21"), "Mon -> Mon");
        check(Dates.plusDays("2026-12-31", 1).equals("2027-01-01"), "year roll");

        String week = "2026-12-21";
        Store s = new Store();
        Seed.apply(s);
        int recipes = s.recipes().size();
        check(recipes == 18, "seed count " + recipes);
        Seed.apply(s);
        check(s.recipes().size() == recipes, "seed twice");
        for (Recipe r : s.recipes()) {
            for (Ingredient g : r.ingredients) {
                check(!g.name.matches("(?i).*(egg(?!plant)|chicken|mutton|fish|meat).*"), "non-veg in " + r.name);
            }
        }

        // grocery: scaling, adding up, pantry
        plan(s, week, "B", "seed-poha", 2);
        plan(s, "2026-12-22", "L", "seed-dal", 4);
        check(line(s, week, "onion|").need == 3, "1 + 1x2 onions");
        check(line(s, week, "salt|") == null, "pantry staple hidden");
        check(line(s, week, "toor dal|cup").need == 2, "scaled");
        s.savePantry("p1", IngredientParser.parse("2 onion"));
        check(line(s, week, "onion|").need == 1, "pantry subtracted");
        s.savePantry("p1", IngredientParser.parse("5 onion"));
        check(line(s, week, "onion|") == null, "pantry covers");
        s.savePantry("p1", IngredientParser.parse("1 kg onion"));
        check(line(s, week, "onion|") == null, "a kilo covers three onions");
        s.savePantry("p1", IngredientParser.parse("100 g onion"));
        check(line(s, week, "onion|").need == 2 && line(s, week, "onion|").note.contains("100 g"), "weight taken off");
        s.delete("p1");
        check(line(s, "2026-12-28", "onion|") == null, "other week empty");

        // ticks
        s.setBought(week, "onion|", 3, true);
        check(line(s, week, "onion|").ticked, "ticked");
        plan(s, "2026-12-23", "D", "seed-rajma", 2);
        check(!line(s, week, "onion|").ticked && line(s, week, "onion|").need == 5, "needs more");
        s.setBought(week, "onion|", 5, true);
        s.setBought(week, "onion|", 5, false);
        check(!line(s, week, "onion|").ticked, "unticked");

        // unit conversion across recipes
        Recipe r = new Recipe();
        r.name = "Test"; r.servings = 2;
        r.ingredients = IngredientParser.parseAll("1 kg curd\n1 tbsp ghee");
        s.saveRecipe(r);
        plan(s, "2026-12-24", "L", r.id, 2);
        plan(s, "2026-12-24", "D", "seed-paratha", 2);
        check(line(s, week, "curd|g").need == 1200 && line(s, week, "curd|g").amount().equals("1.2 kg"), "kg + g");

        // copy week fills empty slots only
        plan(s, "2026-12-28", "B", "seed-oats", 2);
        int added = s.copyWeek(week, "2026-12-28");
        check(added == 4, "copied " + added);
        check(s.plan("2026-12-28", "2026-12-28").size() == 1, "taken slot untouched");
        check(s.copyWeek(week, "2026-12-28") == 0, "copy twice");

        // deleted recipe drops out
        s.delete(r.id);
        check(line(s, week, "curd|g").need == 200, "deleted recipe");

        // save / load round trip
        Store t = new Store();
        t.load(s.save());
        check(t.save().equals(s.save()), "round trip");
        check(t.merge(s.toArray()) == 0, "merge with self");

        check(GroceryPlanner.shareText(s, week).contains("- onion: 500 g"), "share text");
        check(GroceryPlanner.category("green chilli").equals(GroceryPlanner.CATEGORIES[0]), "cat veg");
        check(GroceryPlanner.category("chilli powder").equals(GroceryPlanner.CATEGORIES[3]), "cat spice");
        check(GroceryPlanner.category("coconut milk").equals(GroceryPlanner.CATEGORIES[6]), "cat coconut milk");
        buying();
        changelog();
        moreRecipes();
        cooking();
        updates();
        suggestions();
        shopping();
        soaking();
        useSoon();
        nutrition();
        shops();
        bill();
        gemini();
        invoices();
        pictures();
        videos();
        reels();
        pins();
        tags();
        covers();
        System.out.println("CoreTest: " + checks + " checks passed");
    }
    private static void moreRecipes() throws Exception {
        Store store = new Store();
        Seed.apply(store);
        int before = store.recipes().size();
        Recipe mine = new Recipe();
        mine.name = "bhindi ";
        mine.meals = "L";
        store.saveRecipe(mine);
        MoreRecipes.add(store);
        int after = store.recipes().size();
        check(after == before + 57, "56 new dishes and your own bhindi: " + (after - before));
        java.util.Set<String> names = new java.util.HashSet<String>();
        for (Recipe r : store.recipes()) {
            check(names.add(r.name.trim().toLowerCase()), "no dish twice: " + r.name);
            if (!r.id.startsWith("seed-x-")) continue;
            check(!r.meals.isEmpty() && r.ingredients.size() > 1 && !r.method.isEmpty(), "filled in: " + r.name);
            check(Nutrition.serving(r).known() && Nutrition.serving(r).energy() < 1000, "sane estimate: " + r.name);
        }
        java.util.List<String> offered = new java.util.ArrayList<String>();
        for (Suggester.Pick pick : Suggester.options(store, "2026-12-24", "L", "2026-12-23", 200, 1)) {
            offered.add(pick.main.name);
            if (pick.main.name.equals("Paneer tikka salad")) check(pick.side == null, "no roti with a salad");
        }
        check(offered.contains("Soya keema sabzi"), "soya keema is vegetarian, so it is suggested");
        Recipe toast = store.recipe("seed-x-avocado-toast");
        toast.method = "Ours.";
        store.saveRecipe(toast);
        store.delete("seed-x-momos");
        MoreRecipes.add(store);
        check(store.recipe("seed-x-avocado-toast").method.equals("Ours."), "an edit is kept");
        check(store.recipe("seed-x-momos") == null, "a deleted dish stays deleted");
        // A phone that has not edited it yet takes the edit, not the other way round.
        Store other = new Store();
        Seed.apply(other);
        MoreRecipes.add(other);
        other.merge(store.toArray());
        check(other.recipe("seed-x-avocado-toast").method.equals("Ours."), "the edit reaches the other phone");
        check(other.recipe("seed-x-momos") == null, "and so does the delete");
        check(Staples.basic("turmeric powder") && !Staples.basic("chia seed"), "chia seeds are bought");
    }

    static void wrist() throws Exception {
        Store store = new Store();
        Seed.apply(store);
        String today = Dates.today(), tomorrow = Dates.plusDays(today, 1), monday = Dates.weekStart(today);
        plan(store, today, "L", "seed-side-curd", 2);
        plan(store, today, "L", "seed-dal", 2);
        plan(store, tomorrow, "B", "seed-poha", 2);
        store.saveExtra(null, IngredientParser.parse("2 l milk"), false);
        // The same record the phone's meal notes use.
        store.merge(new org.json.JSONArray().put(new org.json.JSONObject().put("id", "note:" + today + ":L")
                .put("type", "note").put("updatedAt", 2).put("data", new org.json.JSONObject().put("text", "less salt"))));

        org.json.JSONObject state = Wrist.snapshot(store, today, 9);
        org.json.JSONObject next = WristView.next(state, today, tomorrow, 12);
        check(next.getString("date").equals(today) && next.getJSONObject("meal").getString("meal").equals("L"),
                "the watch opens on lunch at noon");
        check(WristView.dishes(next.getJSONObject("meal")).indexOf("\nwith ") > 0, "curd goes beside the dal");
        check(next.getJSONObject("meal").getString("note").equals("less salt"), "the note reaches the watch");
        check(WristView.next(state, today, tomorrow, 23).getString("date").equals(tomorrow), "late means tomorrow");
        check(WristView.next(state, Dates.plusDays(today, 30), Dates.plusDays(today, 31), 9) == null,
                "a summary a month old says nothing");
        check(state.toString().length() < 60000, "small enough for the watch: " + state.toString().length());

        // Ticking an item and a typed one on the watch.
        org.json.JSONArray buy = state.getJSONArray("buy");
        check(buy.length() > 2, "things to buy");
        org.json.JSONObject line = null, milk = null;
        for (int i = 0; i < buy.length(); i++) {
            org.json.JSONObject b = buy.getJSONObject(i);
            if (b.has("key") && line == null) line = b;
            if (b.has("extra")) milk = b;
        }
        org.json.JSONObject tick = new org.json.JSONObject().put("do", "buy").put("week", state.getString("week"))
                .put("key", line.getString("key"));
        org.json.JSONObject tickMilk = new org.json.JSONObject().put("do", "buy")
                .put("week", state.getString("week")).put("extra", milk.getString("extra"));
        org.json.JSONObject seen = WristView.overlay(state, java.util.Arrays.asList(tick, tickMilk));
        check(seen.getJSONArray("buy").length() == buy.length() - 2, "the watch shows the ticks at once");
        check(state.getJSONArray("buy").length() == buy.length(), "without changing what it was told");
        check(Wrist.apply(store, tick) && Wrist.apply(store, tickMilk), "the phone takes the ticks");
        check(!Wrist.apply(store, tick) && !Wrist.apply(store, tickMilk), "a tick sent twice counts once");
        org.json.JSONObject after = Wrist.snapshot(store, today, 9);
        check(after.getJSONArray("buy").length() == buy.length() - 2, "gone from the list");
        check(after.getJSONArray("got").length() == 2, "and listed as ticked");
        org.json.JSONObject untick = new org.json.JSONObject().put("do", "unbuy")
                .put("got", after.getJSONArray("got").getJSONObject(0).getString("got"));
        check(Wrist.apply(store, untick) && !Wrist.apply(store, untick), "untick once");
        check(Wrist.snapshot(store, today, 9).getJSONArray("buy").length() == buy.length() - 1, "back on the list");

        // Marking a dish cooked.
        org.json.JSONObject dal = next.getJSONObject("meal").getJSONArray("dishes").getJSONObject(0);
        org.json.JSONObject cook = new org.json.JSONObject().put("do", "cook").put("date", today)
                .put("id", dal.getString("id"));
        org.json.JSONObject shown = WristView.overlay(state, java.util.Arrays.asList(cook));
        check(WristView.next(shown, today, tomorrow, 12).getJSONObject("meal").getString("meal").equals("D"),
                "lunch is done once its main dish is ticked");
        check(Wrist.apply(store, cook) && !Wrist.apply(store, cook), "cooked once");
        check(Cooking.isCooked(store, dal.getString("id")), "the phone has it as cooked");
        check(Wrist.apply(store, cook.put("do", "uncook")), "and it can be undone");
        check(!Wrist.apply(store, new org.json.JSONObject().put("do", "nonsense")), "unknown asks are ignored");
    }
<<<<<<< HEAD
=======

    static void watchUpdates() throws Exception {
        String repo = "me/app";
        String json = "{\"versionCode\":9,\"versionName\":\"1.9\",\"apkUrl\":\"https://github.com/me/app/releases/download/v1/a.apk\","
                + "\"sha256\":\"aa\",\"watchCode\":7,\"watchName\":\"1.7\",\"watchSha256\":\"bb\","
                + "\"watchUrl\":\"https://github.com/me/app/releases/download/v1/w.apk\"}";
        Update w = Update.watch(repo, json);
        check(w.versionCode == 7 && w.apkUrl.endsWith("w.apk") && w.sha256.equals("bb"), "the watch's own entry");
        check(w.newerThan(6) && !w.newerThan(7), "offered only when the watch app itself moved on");
        check(Update.parse(repo, json).versionCode == 9, "the phone reads the file as before");
        check(Update.watch(repo, "{\"versionCode\":9}") == null, "older releases offer the watch nothing");
        try {
            Update.watch(repo, json.replace("me/app/releases/download/v1/w", "else/app/releases/download/v1/w"));
            check(false, "someone else's file");
        } catch (java.io.IOException expected) {
            check(true, "refused");
        }
    }
>>>>>>> main
}
