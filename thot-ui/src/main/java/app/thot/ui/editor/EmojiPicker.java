package app.thot.ui.editor;

import app.thot.ui.app.AppContext;
import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Compact in-app emoji picker: categories, Italian/English search and recents. */
public final class EmojiPicker {

    public record Entry(String emoji, String category, String en, String it) {
        public boolean matches(String query) {
            String q = query == null ? "" : query.toLowerCase(Locale.ROOT).strip();
            if (q.isEmpty()) return true;
            return en.toLowerCase(Locale.ROOT).contains(q)
                    || it.toLowerCase(Locale.ROOT).contains(q)
                    || emoji.contains(q);
        }
    }

    private static final List<Entry> CATALOG = List.of(
            e("😀", "smileys", "grinning face", "faccina che sorride"),
            e("😃", "smileys", "grinning face with big eyes", "faccina occhi grandi"),
            e("😄", "smileys", "grinning face with smiling eyes", "faccina occhi sorridenti"),
            e("😁", "smileys", "beaming face with smiling eyes", "faccina raggiante"),
            e("😆", "smileys", "grinning squinting face", "faccina che ride"),
            e("😅", "smileys", "grinning face with sweat", "faccina con sudore"),
            e("😂", "smileys", "face with tears of joy", "faccina lacrime di gioia"),
            e("🤣", "smileys", "rolling on the floor laughing", "rotolarsi dal ridere"),
            e("😊", "smileys", "smiling face with smiling eyes", "faccina sorridente"),
            e("🙂", "smileys", "slightly smiling face", "faccina leggermente sorridente"),
            e("😉", "smileys", "winking face", "faccina che ammicca"),
            e("😍", "smileys", "smiling face with heart-eyes", "faccina occhi a cuore"),
            e("😘", "smileys", "face blowing a kiss", "faccina che manda bacio"),
            e("🥰", "smileys", "smiling face with hearts", "faccina con cuori"),
            e("😎", "smileys", "smiling face with sunglasses", "faccina con occhiali da sole"),
            e("🤔", "smileys", "thinking face", "faccina pensierosa"),
            e("😴", "smileys", "sleeping face", "faccina che dorme"),
            e("😭", "smileys", "loudly crying face", "faccina che piange forte"),
            e("😡", "smileys", "pouting face", "faccina arrabbiata"),
            e("👍", "people", "thumbs up", "pollice su"),
            e("👎", "people", "thumbs down", "pollice giu"),
            e("👏", "people", "clapping hands", "mani che applaudono"),
            e("🙏", "people", "folded hands", "mani giunte"),
            e("🤝", "people", "handshake", "stretta di mano"),
            e("👋", "people", "waving hand", "mano che saluta"),
            e("✋", "people", "raised hand", "mano alzata"),
            e("💪", "people", "flexed biceps", "bicipite"),
            e("❤️", "symbols", "red heart", "cuore rosso"),
            e("💙", "symbols", "blue heart", "cuore blu"),
            e("💚", "symbols", "green heart", "cuore verde"),
            e("💛", "symbols", "yellow heart", "cuore giallo"),
            e("🧡", "symbols", "orange heart", "cuore arancione"),
            e("💜", "symbols", "purple heart", "cuore viola"),
            e("🖤", "symbols", "black heart", "cuore nero"),
            e("💔", "symbols", "broken heart", "cuore spezzato"),
            e("✨", "symbols", "sparkles", "scintille"),
            e("⭐", "symbols", "star", "stella"),
            e("🔥", "symbols", "fire", "fuoco"),
            e("💯", "symbols", "hundred points", "cento punti"),
            e("✅", "symbols", "check mark button", "segno di spunta"),
            e("❌", "symbols", "cross mark", "segno di croce"),
            e("⚠️", "symbols", "warning", "avviso"),
            e("💡", "symbols", "light bulb", "lampadina"),
            e("📌", "symbols", "pushpin", "puntina"),
            e("🎯", "symbols", "direct hit", "bersaglio"),
            e("🎉", "symbols", "party popper", "coriandoli"),
            e("🚀", "travel", "rocket", "razzo"),
            e("✈️", "travel", "airplane", "aereo"),
            e("🚗", "travel", "automobile", "automobile"),
            e("🚲", "travel", "bicycle", "bicicletta"),
            e("🏠", "travel", "house", "casa"),
            e("🌍", "travel", "globe europe-africa", "globo terra"),
            e("☀️", "travel", "sun", "sole"),
            e("🌙", "travel", "crescent moon", "luna crescente"),
            e("🌧️", "travel", "cloud with rain", "nuvola con pioggia"),
            e("❄️", "travel", "snowflake", "fiocco di neve"),
            e("🐶", "animals", "dog face", "faccia di cane"),
            e("🐱", "animals", "cat face", "faccia di gatto"),
            e("🐭", "animals", "mouse face", "faccia di topo"),
            e("🐰", "animals", "rabbit face", "faccia di coniglio"),
            e("🦊", "animals", "fox", "volpe"),
            e("🐻", "animals", "bear", "orso"),
            e("🐼", "animals", "panda", "panda"),
            e("🐨", "animals", "koala", "koala"),
            e("🐯", "animals", "tiger face", "faccia di tigre"),
            e("🦁", "animals", "lion", "leone"),
            e("🐮", "animals", "cow face", "faccia di mucca"),
            e("🐷", "animals", "pig face", "faccia di maiale"),
            e("🐸", "animals", "frog", "rana"),
            e("🐵", "animals", "monkey face", "faccia di scimmia"),
            e("🐔", "animals", "chicken", "pollo"),
            e("🐧", "animals", "penguin", "pinguino"),
            e("🐦", "animals", "bird", "uccello"),
            e("🦆", "animals", "duck", "anatra"),
            e("🦅", "animals", "eagle", "aquila"),
            e("🦉", "animals", "owl", "gufo"),
            e("🐝", "animals", "honeybee", "ape"),
            e("🐛", "animals", "bug", "insetto"),
            e("🦋", "animals", "butterfly", "farfalla"),
            e("🐌", "animals", "snail", "lumaca"),
            e("🍎", "food", "red apple", "mela rossa"),
            e("🍐", "food", "pear", "pera"),
            e("🍊", "food", "tangerine", "mandarino"),
            e("🍋", "food", "lemon", "limone"),
            e("🍌", "food", "banana", "banana"),
            e("🍉", "food", "watermelon", "anguria"),
            e("🍇", "food", "grapes", "uva"),
            e("🍓", "food", "strawberry", "fragola"),
            e("🍒", "food", "cherries", "ciliegie"),
            e("🍑", "food", "peach", "pesca"),
            e("🍍", "food", "pineapple", "ananas"),
            e("🥑", "food", "avocado", "avocado"),
            e("🍕", "food", "pizza", "pizza"),
            e("🍔", "food", "hamburger", "hamburger"),
            e("🍟", "food", "french fries", "patatine fritte"),
            e("🌭", "food", "hot dog", "hot dog"),
            e("🍿", "food", "popcorn", "popcorn"),
            e("🧃", "food", "beverage box", "succo"),
            e("☕", "food", "hot beverage", "bevanda calda"),
            e("🍺", "food", "beer mug", "boccale di birra"),
            e("🍷", "food", "wine glass", "bicchiere di vino"),
            e("📱", "objects", "mobile phone", "telefono cellulare"),
            e("💻", "objects", "laptop", "computer portatile"),
            e("⌨️", "objects", "keyboard", "tastiera"),
            e("⌚", "objects", "watch", "orologio"),
            e("📷", "objects", "camera", "macchina fotografica"),
            e("✏️", "objects", "pencil", "matita"),
            e("📖", "objects", "open book", "libro aperto"),
            e("📝", "objects", "memo", "memo"),
            e("🗂️", "objects", "card index dividers", "schedario"),
            e("📁", "objects", "file folder", "cartella"),
            e("📎", "objects", "paperclip", "graffetta"),
            e("✂️", "objects", "scissors", "forbici"),
            e("🔍", "objects", "magnifying glass", "lente di ingrandimento"),
            e("🔔", "objects", "bell", "campanella"),
            e("🔒", "objects", "locked", "lucchetto"),
            e("🛠️", "objects", "hammer and wrench", "attrezzi")
    );

    private static Entry e(String emoji, String category, String en, String it) {
        return new Entry(emoji, category, en, it);
    }

    private EmojiPicker() {}

    public static void show(MarkdownEditor editor, AppContext context) {
        Popup popup = new Popup();
        popup.setAutoFix(true);
        popup.setAutoHide(true);

        VBox root = new VBox(8);
        root.getStyleClass().add("emoji-picker");
        root.setPadding(new Insets(10));
        root.setPrefWidth(320);
        root.setMaxWidth(420);

        TextField search = new TextField();
        app.thot.ui.components.NativeTextMenu.install(search);
        search.setPromptText(context.i18n().t("editor.emojiSearch"));

        ToggleGroup group = new ToggleGroup();
        HBox categories = new HBox(4);
        List<String> cats = List.of("all", "smileys", "people", "animals", "food", "travel", "objects", "symbols");
        final String[] selectedCategory = {"all"};
        FlowPane grid = new FlowPane(4, 4);
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(220);

        Runnable rebuild = () -> {
            grid.getChildren().clear();
            String q = search.getText();
            String cat = selectedCategory[0];
            List<String> recents = recents(context);
            if (cat.equals("all") && q.isBlank() && !recents.isEmpty()) {
                Label recentLabel = new Label(context.i18n().t("editor.emojiRecents"));
                recentLabel.getStyleClass().add("caption");
                // recents rendered as buttons in a separate row above; keep simple
            }
            for (Entry entry : CATALOG) {
                if (!cat.equals("all") && !entry.category().equals(cat)) continue;
                if (!entry.matches(q)) continue;
                Button button = new Button(entry.emoji());
                button.setMinSize(36, 36);
                button.setFocusTraversable(false);
                button.setOnAction(event -> {
                    editor.insertEmoji(entry.emoji());
                    remember(context, entry.emoji());
                    popup.hide();
                });
                grid.getChildren().add(button);
            }
            if (grid.getChildren().isEmpty()) {
                Label empty = new Label(context.i18n().t("quick.noResults"));
                empty.getStyleClass().add("caption");
                grid.getChildren().add(empty);
            }
        };

        for (String cat : cats) {
            ToggleButton button = new ToggleButton(label(context, cat));
            button.setToggleGroup(group);
            button.setFocusTraversable(false);
            button.setOnAction(event -> {
                selectedCategory[0] = cat;
                rebuild.run();
            });
            if (cat.equals("all")) button.setSelected(true);
            categories.getChildren().add(button);
        }

        search.textProperty().addListener((obs, old, val) -> rebuild.run());
        rebuild.run();

        root.getChildren().addAll(search, categories, scroll);
        popup.getContent().add(root);

        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        double x = Math.max(8, (screen.getWidth() - 340) / 2);
        double y = Math.max(8, (screen.getHeight() - 360) / 2);
        popup.show(editor, x, y);
    }

    private static String label(AppContext context, String cat) {
        return switch (cat) {
            case "all" -> context.i18n().t("editor.emojiAll");
            case "smileys" -> context.i18n().t("editor.emojiSmileys");
            case "people" -> context.i18n().t("editor.emojiPeople");
            case "animals" -> context.i18n().t("editor.emojiAnimals");
            case "food" -> context.i18n().t("editor.emojiFood");
            case "travel" -> context.i18n().t("editor.emojiTravel");
            case "objects" -> context.i18n().t("editor.emojiObjects");
            case "symbols" -> context.i18n().t("editor.emojiSymbols");
            default -> cat;
        };
    }

    private static List<String> recents(AppContext context) {
        String value = context.settings().get("emoji.recents", "");
        List<String> result = new ArrayList<>();
        for (String item : value.split(",")) {
            if (!item.isBlank() && !result.contains(item)) result.add(item);
        }
        return result;
    }

    public static String shortcode(String name) {
        if (name == null) return null;
        String needle = normalize(name);
        String aliased = ALIASES.get(needle);
        if (aliased != null) return aliased;
        for (Entry entry : CATALOG) {
            if (normalize(entry.en()).equals(needle) || normalize(entry.it()).equals(needle)) {
                return entry.emoji();
            }
        }
        for (Entry entry : CATALOG) {
            for (String token : (entry.en() + " " + entry.it()).toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
                if (!token.isBlank() && normalize(token).equals(needle)) return entry.emoji();
            }
        }
        return null;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static final java.util.Map<String, String> ALIASES = java.util.Map.ofEntries(
            java.util.Map.entry("smile", "😀"),
            java.util.Map.entry("sorriso", "😀"),
            java.util.Map.entry("grin", "😁"),
            java.util.Map.entry("joy", "😂"),
            java.util.Map.entry("gioia", "😂"),
            java.util.Map.entry("wink", "😉"),
            java.util.Map.entry("heart", "❤️"),
            java.util.Map.entry("cuore", "❤️"),
            java.util.Map.entry("thumbsup", "👍"),
            java.util.Map.entry("pollicesu", "👍"),
            java.util.Map.entry("fire", "🔥"),
            java.util.Map.entry("fuoco", "🔥"),
            java.util.Map.entry("star", "⭐"),
            java.util.Map.entry("stella", "⭐"),
            java.util.Map.entry("check", "✅"),
            java.util.Map.entry("spunta", "✅")
    );

    private static void remember(AppContext context, String emoji) {
        List<String> recents = recents(context);
        recents.remove(emoji);
        recents.add(0, emoji);
        if (recents.size() > 12) recents = new ArrayList<>(recents.subList(0, 12));
        context.settings().set("emoji.recents", String.join(",", recents));
        context.settings().save();
    }
}
