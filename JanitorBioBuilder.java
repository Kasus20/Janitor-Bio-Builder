import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.HyperlinkEvent;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.*;
import javax.swing.text.html.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.io.File;
import java.io.StringReader;
import java.net.URI;
import java.text.DecimalFormatSymbols;
import java.util.*;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class JanitorBioBuilder extends JFrame {

    enum BoxStyle {
        HEADER_BANNER("Header Banner"),
        STANDARD_CARD("Standard Info Card"),
        WARNING_BOX("Warning / Alert Box"),
        ACCENT_ITEM("Scenario / Left-Accent Card"),
        EXTERNAL_LINK("External Link Card (Preset)"),
        DASHED_SECRET("Dashed Secret / Note Box"),
        CHARACTER_STATS("Character Hard Stats (Preset)"),
        RICH_TEXT("Rich Text (No Box Frame)"),
        IMAGE("Image (Separate Element)");

        final String label;
        BoxStyle(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    enum StatType {
        TEXT("Simple Text Field"),
        VALUE_BAR("Value + Bar Graph");

        final String label;
        StatType(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    enum StatUnit {
        NONE("None (Number)", ""),
        CM("Centimeters (cm)", "cm"),
        FEET_INCHES("Feet / Inches (ft'in\")", "ft"),
        KG("Kilograms (kg)", "kg"),
        LBS("Pounds (lbs)", "lbs");

        final String label;
        final String suffix;
        StatUnit(String label, String suffix) {
            this.label = label;
            this.suffix = suffix;
        }
        @Override public String toString() { return label; }
    }

    static class StatField {
        String label;
        StatType type;
        String textValue;
        double numValue;
        double minValue;
        double maxValue;
        StatUnit unit;
        String customSuffix = "";
        int decimals = 0; // 0, 1, or 2 (used when unit == StatUnit.NONE)

        StatField(String label, String textValue) {
            this.label = label;
            this.type = StatType.TEXT;
            this.textValue = textValue;
            this.numValue = 50.0;
            this.minValue = 0.0;
            this.maxValue = 100.0;
            this.unit = StatUnit.NONE;
        }

        StatField(String label, double numValue, double minValue, double maxValue, StatUnit unit) {
            this.label = label;
            this.type = StatType.VALUE_BAR;
            this.textValue = "";
            this.unit = unit == null ? StatUnit.NONE : unit;
            this.minValue = minValue;
            double minStep = getStepSize();
            this.maxValue = Math.max(minValue + minStep, maxValue);
            this.numValue = Math.max(this.minValue, Math.min(this.maxValue, numValue));
        }

        StatField deepCopy() {
            StatField c = new StatField(label, textValue);
            c.type = this.type;
            c.numValue = this.numValue;
            c.minValue = this.minValue;
            c.maxValue = this.maxValue;
            c.unit = this.unit;
            c.customSuffix = this.customSuffix;
            c.decimals = this.decimals;
            return c;
        }

        int getEffectiveDecimals() {
            return (unit == StatUnit.NONE) ? Math.max(0, Math.min(2, decimals)) : 0;
        }

        int getSliderScale() {
            return switch (getEffectiveDecimals()) {
                case 1 -> 10;
                case 2 -> 100;
                default -> 1;
            };
        }

        double getStepSize() {
            return switch (getEffectiveDecimals()) {
                case 1 -> 0.1;
                case 2 -> 0.01;
                default -> 1.0;
            };
        }

        double roundToPrecision(double v) {
            int scale = getSliderScale();
            return Math.round(v * scale) / (double) scale;
        }

        String formatNumber(double val) {
            return switch (unit) {
                case NONE -> {
                    int d = getEffectiveDecimals();
                    double cleaned = roundToPrecision(val);
                    if (cleaned == 0.0) cleaned = 0.0;
                    String numStr = String.format(Locale.ROOT, "%." + d + "f", cleaned);
                    String suf = (customSuffix == null) ? "" : customSuffix;
                    if (suf.isEmpty()) yield numStr;
                    char first = suf.charAt(0);
                    if (Character.isWhitespace(first) || first == '%' || first == '°'
                            || first == '\'' || first == '"' || first == '/') {
                        yield numStr + suf;
                    }
                    yield numStr + " " + suf;
                }
                case CM -> Math.round(val) + " cm";
                case FEET_INCHES -> {
                    long totalIn = Math.round(val);
                    long ft = totalIn / 12;
                    long in = Math.abs(totalIn % 12);
                    yield ft + "'" + in + "\"";
                }
                case KG -> Math.round(val) + " kg";
                case LBS -> Math.round(val) + " lbs";
            };
        }

        String formatDisplayValue() {
            return (type == StatType.TEXT) ? (textValue == null ? "" : textValue) : formatNumber(numValue);
        }

        void convertUnitTo(StatUnit target) {
            if (target == null || target == this.unit) return;
            StatUnit old = this.unit;
            if (old == StatUnit.CM && target == StatUnit.FEET_INCHES) {
                this.minValue = Math.round(this.minValue / 2.54);
                this.maxValue = Math.round(this.maxValue / 2.54);
                this.numValue = Math.round(this.numValue / 2.54);
            } else if (old == StatUnit.FEET_INCHES && target == StatUnit.CM) {
                this.minValue = Math.round(this.minValue * 2.54);
                this.maxValue = Math.round(this.maxValue * 2.54);
                this.numValue = Math.round(this.numValue * 2.54);
            } else if (old == StatUnit.KG && target == StatUnit.LBS) {
                this.minValue = Math.round(this.minValue * 2.20462262);
                this.maxValue = Math.round(this.maxValue * 2.20462262);
                this.numValue = Math.round(this.numValue * 2.20462262);
            } else if (old == StatUnit.LBS && target == StatUnit.KG) {
                this.minValue = Math.round(this.minValue / 2.20462262);
                this.maxValue = Math.round(this.maxValue / 2.20462262);
                this.numValue = Math.round(this.numValue / 2.20462262);
            } else if (target != StatUnit.NONE) {
                this.minValue = Math.round(this.minValue);
                this.maxValue = Math.round(this.maxValue);
                this.numValue = Math.round(this.numValue);
            }
            this.unit = target;
            double step = getStepSize();
            this.minValue = roundToPrecision(this.minValue);
            this.maxValue = roundToPrecision(this.maxValue);
            if (this.maxValue <= this.minValue) {
                this.maxValue = roundToPrecision(this.minValue + step);
            }
            this.numValue = roundToPrecision(Math.max(this.minValue, Math.min(this.maxValue, this.numValue)));
        }

        @Override
        public String toString() {
            String safeLabel = (label == null || label.isBlank()) ? "[Unnamed]" : label;
            if (type == StatType.VALUE_BAR) {
                return "▬▬ " + safeLabel + ": " + formatNumber(numValue)
                        + "  (" + formatNumber(minValue) + " – " + formatNumber(maxValue) + ")";
            }
            String preview = textValue == null ? "" : textValue;
            if (preview.length() > 26) preview = preview.substring(0, 26) + "…";
            return "Aa " + safeLabel + ": " + preview;
        }

        boolean contentEquals(StatField o) {
            if (o == null) return false;
            return Objects.equals(label, o.label)
                    && type == o.type
                    && Objects.equals(textValue, o.textValue)
                    && Double.compare(numValue, o.numValue) == 0
                    && Double.compare(minValue, o.minValue) == 0
                    && Double.compare(maxValue, o.maxValue) == 0
                    && unit == o.unit
                    && Objects.equals(customSuffix, o.customSuffix)
                    && decimals == o.decimals;
        }
    }

    private static int NEXT_BOX_ID = 1;

    static class BioBox {
        final int id;
        String title;
        String subtitle;
        String body;
        BoxStyle style;

        boolean isSubBox = false;
        String subBoxName = "";

        Color frameColor;
        Color titleColor;
        Color contentColor;
        Color bgColor;
        int bgOpacity = 65;
        boolean transparentFill;
        boolean centerText;

        // External Link Card field
        String externalLinkUrl = "https://example.com";

        String imageUrl = "https://via.placeholder.com/600x300.png?text=Character+Image";
        String imageAlt = "Character image";
        boolean imageRounded = true;

        String statQuote = "\"Insert a memorable character quote here.\"";
        boolean statHeaderIsQuote = true;
        List<StatField> stats = createDefaultStats();

        static List<StatField> createDefaultStats() {
            List<StatField> list = new ArrayList<>();
            list.add(new StatField("Name", "Character Name"));
            list.add(new StatField("Gender", "Gender (Pronouns)"));
            list.add(new StatField("Species", "Species / Subtype"));
            list.add(new StatField("Age", 20, 18, 24, StatUnit.NONE));
            list.add(new StatField("Height", 64, 54, 81, StatUnit.FEET_INCHES)); // 5'4" (4'6" - 6'9")
            list.add(new StatField("Weight", 60, 30, 90, StatUnit.KG));
            list.add(new StatField("Occupation", "Occupation / Role"));
            list.add(new StatField("Orientation", "Romantic / Sexual Orientation"));
            list.add(new StatField("#1 Strength", "Primary strength or skill"));
            list.add(new StatField("Signature Trait", "Signature habit or trait"));
            return list;
        }

        BioBox(String title, String subtitle, String body, BoxStyle style,
               Color frameColor, Color titleColor, Color contentColor, Color bgColor,
               boolean transparentFill, boolean centerText) {
            this(NEXT_BOX_ID++, title, subtitle, body, style, frameColor, titleColor, contentColor, bgColor, transparentFill, centerText);
        }

        private BioBox(int id, String title, String subtitle, String body, BoxStyle style,
                       Color frameColor, Color titleColor, Color contentColor, Color bgColor,
                       boolean transparentFill, boolean centerText) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.body = body;
            this.style = style;
            this.frameColor = frameColor;
            this.titleColor = titleColor;
            this.contentColor = contentColor;
            this.bgColor = bgColor;
            this.transparentFill = transparentFill;
            this.centerText = centerText;
        }

        BioBox deepCopy(boolean preserveId) {
            BioBox c = new BioBox(
                    preserveId ? this.id : NEXT_BOX_ID++,
                    title, subtitle, body, style,
                    frameColor, titleColor, contentColor, bgColor,
                    transparentFill, centerText
            );
            c.isSubBox = this.isSubBox;
            c.subBoxName = this.subBoxName;
            c.bgOpacity = this.bgOpacity;
            c.externalLinkUrl = this.externalLinkUrl;
            c.imageUrl = this.imageUrl;
            c.imageAlt = this.imageAlt;
            c.imageRounded = this.imageRounded;
            c.statQuote = this.statQuote;
            c.statHeaderIsQuote = this.statHeaderIsQuote;
            c.stats = new ArrayList<>();
            for (StatField sf : this.stats) c.stats.add(sf.deepCopy());
            return c;
        }

        boolean contentEquals(BioBox o) {
            if (o == null) return false;
            if (id != o.id || style != o.style || isSubBox != o.isSubBox
                    || bgOpacity != o.bgOpacity || transparentFill != o.transparentFill
                    || centerText != o.centerText || imageRounded != o.imageRounded
                    || statHeaderIsQuote != o.statHeaderIsQuote) {
                return false;
            }
            if (!Objects.equals(title, o.title) || !Objects.equals(subtitle, o.subtitle)
                    || !Objects.equals(body, o.body) || !Objects.equals(subBoxName, o.subBoxName)
                    || !Objects.equals(frameColor, o.frameColor) || !Objects.equals(titleColor, o.titleColor)
                    || !Objects.equals(contentColor, o.contentColor) || !Objects.equals(bgColor, o.bgColor)
                    || !Objects.equals(externalLinkUrl, o.externalLinkUrl)
                    || !Objects.equals(imageUrl, o.imageUrl) || !Objects.equals(imageAlt, o.imageAlt)
                    || !Objects.equals(statQuote, o.statQuote)) {
                return false;
            }
            if (stats.size() != o.stats.size()) return false;
            for (int i = 0; i < stats.size(); i++) {
                if (!stats.get(i).contentEquals(o.stats.get(i))) return false;
            }
            return true;
        }

        String getStatsDisplayName() {
            for (StatField sf : stats) {
                if (sf.label != null && sf.label.equalsIgnoreCase("Name")
                        && sf.type == StatType.TEXT && sf.textValue != null && !sf.textValue.isBlank()) {
                    return sf.textValue;
                }
            }
            if (!stats.isEmpty()) {
                String val = stats.get(0).formatDisplayValue();
                if (!val.isBlank()) return val;
            }
            return "[Character Stats]";
        }

        @Override
        public String toString() {
            String subTag = (subBoxName == null || subBoxName.isBlank()) ? "unnamed" : subBoxName;
            String prefix = isSubBox ? "↳ [SUB: " + subTag + "] " : "";
            if (style == BoxStyle.CHARACTER_STATS) {
                return prefix + "📊 Stats: " + getStatsDisplayName();
            }
            if (style == BoxStyle.RICH_TEXT) {
                return prefix + "📝 " + ((title == null || title.isBlank()) ? "[Rich Text]" : title);
            }
            if (style == BoxStyle.EXTERNAL_LINK) {
                return prefix + "🔗 " + ((title == null || title.isBlank()) ? "[External Link]" : title);
            }
            if (style == BoxStyle.IMAGE) {
                String label = (title != null && !title.isBlank()) ? title
                        : ((imageAlt != null && !imageAlt.isBlank()) ? imageAlt : "Image");
                return prefix + "🖼️ " + label;
            }
            if (title == null || title.isBlank()) {
                return isSubBox ? "↳ [SUB: " + subTag + "]" : "[Untitled Box]";
            }
            return prefix + title;
        }
    }

    static class AppSnapshot {
        final List<BioBox> boxes;
        final int selectedBoxIndex;
        final int selectedStatIndex;

        AppSnapshot(List<BioBox> boxes, int selectedBoxIndex, int selectedStatIndex) {
            this.boxes = boxes;
            this.selectedBoxIndex = selectedBoxIndex;
            this.selectedStatIndex = selectedStatIndex;
        }

        boolean contentEquals(AppSnapshot other) {
            if (other == null || boxes.size() != other.boxes.size()) return false;
            for (int i = 0; i < boxes.size(); i++) {
                if (!boxes.get(i).contentEquals(other.boxes.get(i))) return false;
            }
            return true;
        }
    }

    static class BodyElementSpan {
        final int segId;
        final int start;
        final int end;
        final String subBoxKey;

        BodyElementSpan(int segId, int start, int end, String subBoxKey) {
            this.segId = segId;
            this.start = start;
            this.end = end;
            this.subBoxKey = subBoxKey;
        }
    }

    static class QuickStatBinding {
        final JTextField textField;
        final JSlider slider;
        final JLabel valueLabel;

        QuickStatBinding(JTextField textField) {
            this.textField = textField;
            this.slider = null;
            this.valueLabel = null;
        }

        QuickStatBinding(JSlider slider, JLabel valueLabel) {
            this.textField = null;
            this.slider = slider;
            this.valueLabel = valueLabel;
        }
    }

    // Default Janitor AI Example Preview Background Colors
    private static final Color DEFAULT_PREVIEW_BG1   = new Color(0x12101b);
    private static final Color DEFAULT_PREVIEW_BG2   = new Color(0x1c152e);
    private static final Color DEFAULT_PREVIEW_GLOW1 = new Color(108, 72, 198);
    private static final Color DEFAULT_PREVIEW_GLOW2 = new Color(45, 130, 220);

    private Color previewBgColor1   = DEFAULT_PREVIEW_BG1;
    private Color previewBgColor2   = DEFAULT_PREVIEW_BG2;
    private Color previewGlowColor1 = DEFAULT_PREVIEW_GLOW1;
    private Color previewGlowColor2 = DEFAULT_PREVIEW_GLOW2;

    private final JButton previewBg1Btn     = new JButton("Base 1");
    private final JButton previewBg2Btn     = new JButton("Base 2");
    private final JButton previewGlow1Btn   = new JButton("Glow 1");
    private final JButton previewGlow2Btn   = new JButton("Glow 2");
    private final JButton previewBgResetBtn = new JButton("Reset");

    // Theme Palette
    private boolean darkMode = true;
    private Color themeWindowBg;
    private Color themePanelBg;
    private Color themeInputBg;
    private Color themeTextFg;
    private Color themeMutedFg;
    private Color themeButtonBg;
    private Color themeBorder;
    private Color themeSelectBg;
    private Color themeSelectFg;
    private Color themeHoverBg;

    private final DefaultListModel<BioBox> boxListModel = new DefaultListModel<>();
    private final JList<BioBox> boxList = new JList<>(boxListModel);

    // Top Bar Controls
    private final JButton undoBtn = new JButton("↩ Undo (Ctrl+Z)");
    private final JButton redoBtn = new JButton("↪ Redo (Ctrl+Y)");
    private final JButton themeToggleBtn = new JButton("☀️ Light Mode");

    // Undo / Redo History
    private static final int MAX_UNDO_HISTORY = 80;
    private final Deque<AppSnapshot> undoStack = new ArrayDeque<>();
    private final Deque<AppSnapshot> redoStack = new ArrayDeque<>();
    private AppSnapshot committedSnapshot = null;
    private final javax.swing.Timer undoCommitTimer;

    // Shared Controls
    private final JComboBox<BoxStyle> styleCombo = new JComboBox<>(BoxStyle.values());
    private final JCheckBox subBoxCheck = new JCheckBox("Is Sub-Box", false);
    private final JPanel subBoxRowPanel = new JPanel(new BorderLayout(6, 0));
    private final JLabel subBoxRowLabel = new JLabel("Sub-Box Key:");
    private final JTextField subBoxNameField = new JTextField();
    private final JButton copySubBoxKeyBtn = new JButton("Copy ((SUB-BOX:...))");

    private final JButton frameColorBtn = new JButton("Frame");
    private final JButton titleColorBtn = new JButton("Title");
    private final JButton contentColorBtn = new JButton("Content");
    private final JButton bgColorBtn = new JButton("Background");
    private final JCheckBox noFillCheck = new JCheckBox("No Fill", false);
    private final JSlider opacitySlider = new JSlider(10, 100, 65);
    private final JLabel opacityValueLabel = new JLabel("65%");
    private final JCheckBox centerCheck = new JCheckBox("Center Align", false);

    private final CardLayout editorCardLayout = new CardLayout();
    private final JPanel dynamicEditorPanel = new JPanel(editorCardLayout);

    // Standard / Rich Text / External Link Editor
    private final JLabel titleLabel = new JLabel("Title:");
    private final JTextField titleField = new JTextField();
    private final JLabel subtitleLabel = new JLabel("Subtitle:");
    private final JTextField subtitleField = new JTextField();
    private final JLabel linkUrlLabel = new JLabel("Link URL:");
    private final JTextField linkUrlField = new JTextField();
    private final JTextPane bodyPane = new JTextPane() {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };

    // Image Editor Fields
    private final JTextField imageLabelField = new JTextField();
    private final JTextField imageUrlField = new JTextField();
    private final JTextField imageAltField = new JTextField();
    private final JCheckBox imageRoundedCheck = new JCheckBox("Rounded Corners", true);

    // Customizable Character Stats Editor
    private final JLabel statHeaderModeLabel = new JLabel("Quote (Bold Italic):");
    private final JTextField quoteField = new JTextField();
    private final JButton statHeaderSwitchBtn = new JButton("Quote ⇄ Title");

    private final JPanel quickStatsFormPanel = new JPanel(new GridBagLayout());
    private JScrollPane quickStatsScroll;
    private final Map<StatField, QuickStatBinding> quickStatBindings = new IdentityHashMap<>();

    private final DefaultListModel<StatField> statsListModel = new DefaultListModel<>();
    private final JList<StatField> statsList = new JList<>(statsListModel);
    private final JTextField statLabelField = new JTextField();
    private final JComboBox<StatType> statTypeCombo = new JComboBox<>(StatType.values());
    private final CardLayout statDetailCardLayout = new CardLayout();
    private final JPanel statDetailCards = new JPanel(statDetailCardLayout);
    private final JTextField statTextValueField = new JTextField();
    private final JComboBox<StatUnit> statUnitCombo = new JComboBox<>(StatUnit.values());
    private final JLabel customUnitRowLabel = new JLabel("Suffix / Decimals:");
    private final JPanel customUnitRowPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
    private final JTextField statCustomSuffixField = new JTextField(8);
    private final JComboBox<Integer> statDecimalsCombo = new JComboBox<>(new Integer[]{0, 1, 2});
    private final JSpinner statMinSpinner = new JSpinner(new SpinnerNumberModel(Double.valueOf(0.0), Double.valueOf(-100000.0), Double.valueOf(100000.0), Double.valueOf(1.0)));
    private final JLabel statMinDisplayLbl = new JLabel("");
    private final JSpinner statMaxSpinner = new JSpinner(new SpinnerNumberModel(Double.valueOf(100.0), Double.valueOf(-100000.0), Double.valueOf(100000.0), Double.valueOf(1.0)));
    private final JLabel statMaxDisplayLbl = new JLabel("");
    private final JSlider statValueSlider = new JSlider(0, 100, 50);
    private final JSpinner statValueSpinner = new JSpinner(new SpinnerNumberModel(Double.valueOf(50.0), Double.valueOf(-100000.0), Double.valueOf(100000.0), Double.valueOf(1.0)));
    private final JLabel statValueDisplayLbl = new JLabel("50");

    // Preview & Output
    private final PreviewEditorPane livePreview = new PreviewEditorPane();
    private JScrollPane previewScroll;
    private final JTextArea htmlOutput = new JTextArea();
    private JScrollPane htmlOutputScroll;

    // Hover Highlight State
    private int hoveredListIndex = -1;
    private int hoveredListBoxId = -1;
    private int hoveredEditorSegmentId = -1;
    private int hoveredEditorSubBoxId = -1;
    private Object editorHoverHighlightTag = null;
    private final List<BodyElementSpan> currentEditorSpans = new ArrayList<>();
    private int nextPreviewSegId = 1;

    // Syntax Highlighting Styles
    private final SimpleAttributeSet normalTextAttr = new SimpleAttributeSet();
    private final SimpleAttributeSet grayTagAttr = new SimpleAttributeSet();
    private final SimpleAttributeSet subBoxKeyAttr = new SimpleAttributeSet();

    private boolean isUpdatingUI = false;
    private boolean isUpdatingStatUI = false;
    private boolean isHighlighting = false;
    private int lastPreviewWidth = -1;
    private int subBoxCounter = 1;

    private final Set<JButton> swatchButtons = new HashSet<>();

    public JanitorBioBuilder() {
        super("Janitor AI Bio & Box Builder");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1380, 890);
        setLocationRelativeTo(null);

        undoCommitTimer = new javax.swing.Timer(450, e -> commitPendingHistory());
        undoCommitTimer.setRepeats(false);

        swatchButtons.add(frameColorBtn);
        swatchButtons.add(titleColorBtn);
        swatchButtons.add(contentColorBtn);
        swatchButtons.add(bgColorBtn);
        swatchButtons.add(previewBg1Btn);
        swatchButtons.add(previewBg2Btn);
        swatchButtons.add(previewGlow1Btn);
        swatchButtons.add(previewGlow2Btn);

        boxListModel.addElement(new BioBox(
                "[Character Name] // [Designation]",
                "Age: 20 • Height • Species • Genre / Tags",
                "",
                BoxStyle.HEADER_BANNER,
                new Color(0x2b8aff),
                new Color(0x2b8aff),
                Color.WHITE,
                new Color(0x181a20),
                false,
                true
        ));

        BioBox placeholderStats = new BioBox(
                "", "", "",
                BoxStyle.CHARACTER_STATS,
                new Color(0x3898ff),
                new Color(0x3898ff),
                Color.WHITE,
                new Color(0x181a20),
                false,
                false
        );
        boxListModel.addElement(placeholderStats);

        boxListModel.addElement(new BioBox(
                "⚠️ CONTENT WARNING",
                "",
                "List any sensitive themes, content warnings, or roleplay notes here so readers know what to expect.",
                BoxStyle.WARNING_BOX,
                new Color(0xff3b3b),
                new Color(0xff3b3b),
                Color.WHITE,
                new Color(0x2b1619),
                false,
                true
        ));

        initLayout();
        installGlobalUndoShortcuts();
        applyTheme(true);
        boxList.setSelectedIndex(1);
        refreshOutputs();
        committedSnapshot = captureSnapshot();
        updateUndoRedoButtons();
    }

    // ==================== UNDO / REDO ENGINE (Ctrl+Z / Strg+Z) ====================

    private void installGlobalUndoShortcuts() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED) return false;
            Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (owner == null || SwingUtilities.getWindowAncestor(owner) != JanitorBioBuilder.this) {
                return false;
            }
            int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
            int mods = e.getModifiersEx();
            if ((mods & menuMask) != 0 && (mods & InputEvent.ALT_DOWN_MASK) == 0) {
                if (e.getKeyCode() == KeyEvent.VK_Z) {
                    if ((mods & InputEvent.SHIFT_DOWN_MASK) != 0) redo();
                    else undo();
                    return true;
                }
                if (e.getKeyCode() == KeyEvent.VK_Y) {
                    redo();
                    return true;
                }
            }
            return false;
        });
    }

    private AppSnapshot captureSnapshot() {
        List<BioBox> copy = new ArrayList<>(boxListModel.size());
        for (int i = 0; i < boxListModel.size(); i++) {
            copy.add(boxListModel.get(i).deepCopy(true));
        }
        return new AppSnapshot(copy, boxList.getSelectedIndex(), statsList.getSelectedIndex());
    }

    private void scheduleContinuousHistoryCommit() {
        if (isUpdatingUI || isUpdatingStatUI || isHighlighting) return;
        undoCommitTimer.restart();
        updateUndoRedoButtons();
    }

    private void commitPendingHistory() {
        undoCommitTimer.stop();
        if (committedSnapshot == null) {
            committedSnapshot = captureSnapshot();
            updateUndoRedoButtons();
            return;
        }
        AppSnapshot current = captureSnapshot();
        if (!current.contentEquals(committedSnapshot)) {
            pushUndo(committedSnapshot);
            committedSnapshot = current;
            redoStack.clear();
        }
        updateUndoRedoButtons();
    }

    private void recordDiscreteHistoryChange(Runnable mutation) {
        commitPendingHistory();
        mutation.run();
        AppSnapshot after = captureSnapshot();
        if (committedSnapshot != null && !after.contentEquals(committedSnapshot)) {
            pushUndo(committedSnapshot);
            committedSnapshot = after;
            redoStack.clear();
        }
        updateUndoRedoButtons();
    }

    private void pushUndo(AppSnapshot snap) {
        undoStack.push(snap);
        while (undoStack.size() > MAX_UNDO_HISTORY) {
            undoStack.removeLast();
        }
    }

    private void undo() {
        undoCommitTimer.stop();
        AppSnapshot current = captureSnapshot();

        if (committedSnapshot != null && !current.contentEquals(committedSnapshot)) {
            redoStack.push(current);
            restoreSnapshot(committedSnapshot);
            updateUndoRedoButtons();
            return;
        }

        if (undoStack.isEmpty()) return;
        if (committedSnapshot != null) redoStack.push(committedSnapshot);
        AppSnapshot prev = undoStack.pop();
        committedSnapshot = prev;
        restoreSnapshot(prev);
        updateUndoRedoButtons();
    }

    private void redo() {
        undoCommitTimer.stop();
        if (redoStack.isEmpty()) return;
        if (committedSnapshot != null) pushUndo(committedSnapshot);
        AppSnapshot next = redoStack.pop();
        committedSnapshot = next;
        restoreSnapshot(next);
        updateUndoRedoButtons();
    }

    private void restoreSnapshot(AppSnapshot snap) {
        isUpdatingUI = true;
        isUpdatingStatUI = true;
        clearEditorHover();

        boxListModel.clear();
        for (BioBox b : snap.boxes) {
            boxListModel.addElement(b.deepCopy(true));
        }

        int selBox = snap.selectedBoxIndex;
        if (selBox >= 0 && selBox < boxListModel.size()) {
            boxList.setSelectedIndex(selBox);
        } else if (!boxListModel.isEmpty()) {
            boxList.setSelectedIndex(0);
        }

        isUpdatingUI = false;
        isUpdatingStatUI = false;

        loadSelectedBox(false);
        BioBox active = boxList.getSelectedValue();
        if (active != null && active.style == BoxStyle.CHARACTER_STATS && !statsListModel.isEmpty()) {
            int selStat = Math.max(0, Math.min(snap.selectedStatIndex, statsListModel.size() - 1));
            statsList.setSelectedIndex(selStat);
            loadSelectedStat();
        }
        refreshOutputs();
    }

    private void updateUndoRedoButtons() {
        boolean hasUncommitted = committedSnapshot != null && !captureSnapshot().contentEquals(committedSnapshot);
        undoBtn.setEnabled(!undoStack.isEmpty() || hasUncommitted);
        redoBtn.setEnabled(!redoStack.isEmpty());
    }

    // ==================== MAIN LAYOUT ====================

    private void initLayout() {
        JPanel root = new JPanel(new BorderLayout(10, 8));
        root.setBorder(new EmptyBorder(8, 10, 10, 10));
        setContentPane(root);

        // TOP BAR
        JPanel topBar = new JPanel(new BorderLayout());
        JLabel appHeader = new JLabel("  Janitor AI Bio & Box Builder");
        appHeader.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        topBar.add(appHeader, BorderLayout.WEST);

        JPanel topActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        undoBtn.setFocusable(false);
        redoBtn.setFocusable(false);
        themeToggleBtn.setFocusable(false);
        undoBtn.addActionListener(e -> undo());
        redoBtn.addActionListener(e -> redo());
        themeToggleBtn.addActionListener(e -> applyTheme(!darkMode));
        topActions.add(undoBtn);
        topActions.add(redoBtn);
        topActions.add(themeToggleBtn);
        topBar.add(topActions, BorderLayout.EAST);
        root.add(topBar, BorderLayout.NORTH);

        // LEFT PANEL
        JPanel leftPanel = new JPanel(new BorderLayout(6, 6));
        leftPanel.setPreferredSize(new Dimension(270, 0));
        leftPanel.setBorder(BorderFactory.createTitledBorder("1. Bio Elements (Hover to Highlight)"));

        boxList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        boxList.setCellRenderer(new HoverAwareListCellRenderer());
        boxList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !isUpdatingUI) loadSelectedBox(true);
        });

        boxList.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = boxList.locationToIndex(e.getPoint());
                int newHoverId = -1;
                int newHoverIdx = -1;
                if (idx >= 0 && idx < boxListModel.size()) {
                    Rectangle bounds = boxList.getCellBounds(idx, idx);
                    if (bounds != null && bounds.contains(e.getPoint())) {
                        newHoverIdx = idx;
                        newHoverId = boxListModel.get(idx).id;
                    }
                }
                if (newHoverIdx != hoveredListIndex || newHoverId != hoveredListBoxId) {
                    hoveredListIndex = newHoverIdx;
                    hoveredListBoxId = newHoverId;
                    boxList.repaint();
                    livePreview.repaint();
                }
            }
        });
        boxList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredListIndex != -1 || hoveredListBoxId != -1) {
                    hoveredListIndex = -1;
                    hoveredListBoxId = -1;
                    boxList.repaint();
                    livePreview.repaint();
                }
            }
        });

        leftPanel.add(new JScrollPane(boxList), BorderLayout.CENTER);

        JPanel listButtons = new JPanel(new GridLayout(6, 2, 5, 5));
        JButton addBoxBtn = new JButton("+ Standard Box");
        JButton addSubBoxBtn = new JButton("+ Sub Box");
        JButton addRichBtn = new JButton("+ Rich Text");
        JButton addImageBtn = new JButton("+ Image");
        JButton addStatsBtn = new JButton("+ Stats Preset");
        JButton addExtLinkBtn = new JButton("+ External Link");
        JButton addEditorLinkBtn = new JButton("+ Link to Editor");
        JButton importBtn = new JButton("📥 Import HTML");
        JButton upBtn = new JButton("Move Up");
        JButton downBtn = new JButton("Move Down");
        JButton dupBtn = new JButton("Duplicate");
        JButton delBtn = new JButton("Delete");

        importBtn.setFont(importBtn.getFont().deriveFont(Font.BOLD));

        addBoxBtn.addActionListener(e -> recordDiscreteHistoryChange(() -> {
            Color frame = new Color(0x3898ff);
            BioBox newBox = new BioBox(
                    "Section Title", "",
                    "Write your section content here. Insert a sub-box with ((SUB-BOX:Name)).",
                    BoxStyle.STANDARD_CARD, frame, frame, Color.WHITE,
                    new Color(0x181a20), false, true
            );
            boxListModel.addElement(newBox);
            boxList.setSelectedValue(newBox, true);
            refreshOutputs();
        }));

        addSubBoxBtn.addActionListener(e -> recordDiscreteHistoryChange(() -> {
            String keyName = nextUniqueSubBoxName("SubBox" + subBoxCounter++);
            Color frame = new Color(0xff2ad4);
            BioBox subBox = new BioBox(
                    "Sub-Box Title", "(optional subtitle)", "Sub-box content goes here.",
                    BoxStyle.ACCENT_ITEM, frame, frame, Color.WHITE,
                    new Color(0x20232b), false, false
            );
            subBox.isSubBox = true;
            subBox.subBoxName = keyName;
            boxListModel.addElement(subBox);
            boxList.setSelectedValue(subBox, true);
            refreshOutputs();
        }));

        addRichBtn.addActionListener(e -> recordDiscreteHistoryChange(() -> {
            Color frame = new Color(0x3898ff);
            BioBox richBox = new BioBox(
                    "Rich Text Block", "",
                    "<h2 style=\"text-align: center;\"><span style=\"color: #3898ff;\"><strong>Section Heading</strong></span></h2>\n<p style=\"text-align: center;\">Write unframed Janitor AI rich text here.</p>",
                    BoxStyle.RICH_TEXT, frame, frame, Color.WHITE,
                    new Color(0x181a20), true, false
            );
            boxListModel.addElement(richBox);
            boxList.setSelectedValue(richBox, true);
            refreshOutputs();
        }));

        addImageBtn.addActionListener(e -> recordDiscreteHistoryChange(() -> {
            Color frame = new Color(0x3898ff);
            BioBox imgBox = new BioBox(
                    "Image Block", "", "",
                    BoxStyle.IMAGE, frame, frame, Color.WHITE,
                    new Color(0x181a20), true, true
            );
            boxListModel.addElement(imgBox);
            boxList.setSelectedValue(imgBox, true);
            refreshOutputs();
        }));

        addStatsBtn.addActionListener(e -> recordDiscreteHistoryChange(() -> {
            Color frame = new Color(0x3898ff);
            BioBox statsBox = new BioBox(
                    "", "", "",
                    BoxStyle.CHARACTER_STATS, frame, frame, Color.WHITE,
                    new Color(0x181a20), false, false
            );
            boxListModel.addElement(statsBox);
            boxList.setSelectedValue(statsBox, true);
            refreshOutputs();
        }));

        addExtLinkBtn.addActionListener(e -> recordDiscreteHistoryChange(() -> {
            Color frame = new Color(0x3898ff);
            BioBox linkBox = new BioBox(
                    "External Link Title",
                    "(click card to open)",
                    "Describe where this link goes.",
                    BoxStyle.EXTERNAL_LINK, frame, frame, Color.WHITE,
                    new Color(0x20232b), false, false
            );
            linkBox.externalLinkUrl = "https://example.com";
            boxListModel.addElement(linkBox);
            boxList.setSelectedValue(linkBox, true);
            refreshOutputs();
        }));

        addEditorLinkBtn.addActionListener(e -> addLinkToEditorPreset());

        importBtn.addActionListener(e -> showImportHtmlDialog());
        dupBtn.addActionListener(e -> duplicateSelectedBox());

        delBtn.addActionListener(e -> {
            int idx = boxList.getSelectedIndex();
            if (idx >= 0) {
                recordDiscreteHistoryChange(() -> {
                    boxListModel.remove(idx);
                    if (!boxListModel.isEmpty()) {
                        boxList.setSelectedIndex(Math.min(idx, boxListModel.size() - 1));
                    }
                    refreshOutputs();
                });
            }
        });

        upBtn.addActionListener(e -> moveSelected(-1));
        downBtn.addActionListener(e -> moveSelected(1));

        listButtons.add(addBoxBtn);
        listButtons.add(addSubBoxBtn);
        listButtons.add(addRichBtn);
        listButtons.add(addImageBtn);
        listButtons.add(addStatsBtn);
        listButtons.add(addExtLinkBtn);
        listButtons.add(addEditorLinkBtn);
        listButtons.add(importBtn);
        listButtons.add(upBtn);
        listButtons.add(downBtn);
        listButtons.add(dupBtn);
        listButtons.add(delBtn);
        leftPanel.add(listButtons, BorderLayout.SOUTH);

        // CENTER PANEL
        JPanel centerPanel = new JPanel(new BorderLayout(8, 8));
        centerPanel.setBorder(BorderFactory.createTitledBorder("2. Edit Selected Element"));

        JPanel sharedTopForm = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 4, 3, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        JPanel styleRow = new JPanel(new BorderLayout(8, 0));
        styleRow.add(styleCombo, BorderLayout.CENTER);
        styleRow.add(subBoxCheck, BorderLayout.EAST);
        addFormRow(sharedTopForm, gbc, 0, "Element Style:", styleRow);

        subBoxRowPanel.add(subBoxNameField, BorderLayout.CENTER);
        subBoxRowPanel.add(copySubBoxKeyBtn, BorderLayout.EAST);
        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        sharedTopForm.add(subBoxRowLabel, gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        sharedTopForm.add(subBoxRowPanel, gbc);

        JPanel colorRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        colorRow.add(frameColorBtn);
        colorRow.add(titleColorBtn);
        colorRow.add(contentColorBtn);
        colorRow.add(bgColorBtn);
        colorRow.add(noFillCheck);
        addFormRow(sharedTopForm, gbc, 2, "Colors:", colorRow);

        JPanel opacityAlignRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        opacitySlider.setPreferredSize(new Dimension(120, 22));
        opacityValueLabel.setPreferredSize(new Dimension(38, 20));
        opacityAlignRow.add(new JLabel("Fill Opacity:"));
        opacityAlignRow.add(opacitySlider);
        opacityAlignRow.add(opacityValueLabel);
        opacityAlignRow.add(Box.createHorizontalStrut(10));
        opacityAlignRow.add(centerCheck);
        addFormRow(sharedTopForm, gbc, 3, "Fill & Align:", opacityAlignRow);

        centerPanel.add(sharedTopForm, BorderLayout.NORTH);

        JPanel standardEditor = buildStandardEditor();
        JPanel statsEditor = buildStatsEditor();
        JPanel imageEditor = buildImageEditor();
        dynamicEditorPanel.add(standardEditor, "STANDARD");
        dynamicEditorPanel.add(statsEditor, "STATS");
        dynamicEditorPanel.add(imageEditor, "IMAGE");

        centerPanel.add(dynamicEditorPanel, BorderLayout.CENTER);

        // RIGHT PANEL
        JSplitPane rightSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        rightSplit.setResizeWeight(0.60);
        rightSplit.setPreferredSize(new Dimension(500, 0));

        JPanel previewPanel = new JPanel(new BorderLayout(4, 4));
        previewPanel.setBorder(BorderFactory.createTitledBorder("3. Visual Preview (Janitor-Style Translucent Fill)"));

        JPanel previewBgBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        previewBgBar.add(new JLabel("Preview BG:"));
        previewBg1Btn.setMargin(new Insets(2, 6, 2, 6));
        previewBg2Btn.setMargin(new Insets(2, 6, 2, 6));
        previewGlow1Btn.setMargin(new Insets(2, 6, 2, 6));
        previewGlow2Btn.setMargin(new Insets(2, 6, 2, 6));
        previewBgResetBtn.setMargin(new Insets(2, 6, 2, 6));
        previewBg1Btn.setFocusable(false);
        previewBg2Btn.setFocusable(false);
        previewGlow1Btn.setFocusable(false);
        previewGlow2Btn.setFocusable(false);
        previewBgResetBtn.setFocusable(false);
        previewBg1Btn.setToolTipText("Top-left gradient background color");
        previewBg2Btn.setToolTipText("Bottom-right gradient background color");
        previewGlow1Btn.setToolTipText("Top-left translucent glow oval color");
        previewGlow2Btn.setToolTipText("Bottom-right translucent glow oval color");
        previewBgResetBtn.setToolTipText("Restore default Janitor AI preview background colors");

        previewBgBar.add(previewBg1Btn);
        previewBgBar.add(previewBg2Btn);
        previewBgBar.add(previewGlow1Btn);
        previewBgBar.add(previewGlow2Btn);
        previewBgBar.add(previewBgResetBtn);
        previewPanel.add(previewBgBar, BorderLayout.NORTH);

        livePreview.setEditorKit(new CustomPreviewEditorKit());
        livePreview.setContentType("text/html");
        livePreview.setEditable(false);
        livePreview.setOpaque(false);

        // Clickable links and External Link cards inside preview
        livePreview.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                if (e.getURL() != null) {
                    openUrlInBrowser(e.getURL().toString());
                } else if (e.getDescription() != null && !e.getDescription().isBlank()) {
                    openUrlInBrowser(e.getDescription());
                }
            }
        });
        livePreview.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                BioBox hit = findPreviewBoxAtPoint(e.getPoint());
                boolean overExternalCard = (hit != null && hit.style == BoxStyle.EXTERNAL_LINK);
                boolean overAnchor = hasAnchorAtPoint(e.getPoint());
                livePreview.setCursor(Cursor.getPredefinedCursor(
                        (overExternalCard || overAnchor) ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
        });
        livePreview.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                if (hasAnchorAtPoint(e.getPoint())) return; // Handled by HyperlinkListener
                BioBox hit = findPreviewBoxAtPoint(e.getPoint());
                if (hit != null && hit.style == BoxStyle.EXTERNAL_LINK
                        && hit.externalLinkUrl != null && !hit.externalLinkUrl.isBlank()
                        && !"#".equals(hit.externalLinkUrl.trim())) {
                    openUrlInBrowser(hit.externalLinkUrl.trim());
                }
            }
        });

        if (livePreview.getCaret() instanceof DefaultCaret dc) {
            dc.setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        }

        previewScroll = new JScrollPane(livePreview);
        previewScroll.getViewport().setBackground(previewBgColor1);
        previewScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        previewPanel.add(previewScroll, BorderLayout.CENTER);

        previewScroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int w = previewScroll.getViewport().getWidth();
                if (w > 0 && Math.abs(w - lastPreviewWidth) > 12) {
                    lastPreviewWidth = w;
                    refreshPreviewOnly();
                }
            }
        });

        JPanel outputPanel = new JPanel(new BorderLayout(5, 5));
        outputPanel.setBorder(BorderFactory.createTitledBorder("4. Janitor AI HTML (Zero-Indent Safe)"));
        htmlOutput.setEditable(false);
        htmlOutput.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        htmlOutput.setLineWrap(true);
        if (htmlOutput.getCaret() instanceof DefaultCaret dc) {
            dc.setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        }
        htmlOutputScroll = new JScrollPane(htmlOutput);
        outputPanel.add(htmlOutputScroll, BorderLayout.CENTER);

        JButton copyBtn = new JButton("📋 Copy HTML for Janitor AI");
        copyBtn.setFont(copyBtn.getFont().deriveFont(Font.BOLD, 13f));
        copyBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(htmlOutput.getText()), null);
            JOptionPane.showMessageDialog(this, "Copied! Paste directly into Janitor AI's Character Bio.");
        });
        outputPanel.add(copyBtn, BorderLayout.SOUTH);

        rightSplit.setTopComponent(previewPanel);
        rightSplit.setBottomComponent(outputPanel);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, centerPanel, rightSplit);
        mainSplit.setResizeWeight(0.52);

        root.add(leftPanel, BorderLayout.WEST);
        root.add(mainSplit, BorderLayout.CENTER);

        attachListeners();
        installRichTextShortcuts();
    }

    private void addLinkToEditorPreset() {
        recordDiscreteHistoryChange(() -> {
            String toolKey = nextUniqueSubBoxName("Link to Editor - Tool");
            String featuresKey = nextUniqueSubBoxName("Link to Editor - Features");

            Color outerOrange = new Color(0xff8900);
            Color toolBlue = new Color(0x0066ff);
            Color listOrange = new Color(0xff6600);

            BioBox outerBox = new BioBox(
                    "psst- hey there..",
                    "U don't need to be a hacker to use boxes and frames in ur bios",
                    "((SUB-BOX:" + toolKey + "))",
                    BoxStyle.DASHED_SECRET,
                    outerOrange, outerOrange, Color.WHITE,
                    new Color(0x181a20), false, true
            );
            outerBox.bgOpacity = 65;

            BioBox toolSubBox = new BioBox(
                    "sus gave us a tool",
                    "check this out on github",
                    "<strong><span style=\"color: #9999ff;\"><a rel=\"noopener noreferrer\" href=\"https://github.com/Kasus20/Janitor-Bio-Builder/tree/main/\" target=\"_blank\">a free download tool to create and manage box content in my bot or profile bio</a></span></strong>\n"
                            + "((SUB-BOX:" + featuresKey + "))\n"
                            + "<h6>The code is made by k-sus using Gemini. Everyone is allowed to use and edit its content for public and private resons as long as public products stay free and the source project is linked.</h6>\n"
                            + "~ k-sus",
                    BoxStyle.ACCENT_ITEM,
                    toolBlue, toolBlue, Color.WHITE,
                    new Color(0x20232b), false, false
            );
            toolSubBox.bgOpacity = 65;
            toolSubBox.isSubBox = true;
            toolSubBox.subBoxName = toolKey;

            BioBox featuresSubBox = new BioBox(
                    "",
                    "",
                    "<ul>\n"
                            + "<li>multiple box presets</li>\n"
                            + "<li>highly customizable</li>\n"
                            + "<li>boxes inside boxes</li>\n"
                            + "<li>instant preview</li>\n"
                            + "<li>HTML import AND export</li>\n"
                            + "</ul>",
                    BoxStyle.ACCENT_ITEM,
                    listOrange, listOrange, Color.WHITE,
                    new Color(0x20232b), false, false
            );
            featuresSubBox.bgOpacity = 65;
            featuresSubBox.isSubBox = true;
            featuresSubBox.subBoxName = featuresKey;

            boxListModel.addElement(outerBox);
            boxListModel.addElement(toolSubBox);
            boxListModel.addElement(featuresSubBox);
            boxList.setSelectedValue(outerBox, true);
            refreshOutputs();
        });
    }

    private BioBox findPreviewBoxAtPoint(Point pt) {
        if (!(livePreview.getDocument() instanceof HTMLDocument doc)) return null;
        int pos = livePreview.viewToModel2D(pt);
        if (pos < 0 || pos >= doc.getLength()) return null;
        Element elem = doc.getCharacterElement(pos);
        while (elem != null) {
            PreviewMeta meta = parsePreviewMeta(elem.getAttributes());
            if (meta.boxId >= 0) {
                return findBoxById(meta.boxId);
            }
            elem = elem.getParentElement();
        }
        return null;
    }

    private boolean hasAnchorAtPoint(Point pt) {
        if (!(livePreview.getDocument() instanceof HTMLDocument doc)) return false;
        int pos = livePreview.viewToModel2D(pt);
        if (pos < 0 || pos >= doc.getLength()) return false;
        Element elem = doc.getCharacterElement(pos);
        AttributeSet attrs = elem.getAttributes();
        return attrs.getAttribute(HTML.Tag.A) != null;
    }

    private BioBox findBoxById(int id) {
        for (int i = 0; i < boxListModel.size(); i++) {
            BioBox b = boxListModel.get(i);
            if (b.id == id) return b;
        }
        return null;
    }

    private void openUrlInBrowser(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return;
        String url = rawUrl.trim();
        if (!url.matches("(?i)^[a-z][a-z0-9+.-]*:.*")) {
            url = "https://" + url;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not open link:\n" + url, "Open Link", JOptionPane.WARNING_MESSAGE);
        }
    }

    // ==================== LIGHT / DARK THEME ENGINE ====================

    private void applyTheme(boolean dark) {
        this.darkMode = dark;
        if (dark) {
            themeWindowBg = new Color(0x181a20);
            themePanelBg  = new Color(0x1e2128);
            themeInputBg  = new Color(0x13151b);
            themeTextFg   = new Color(0xe8ebf2);
            themeMutedFg  = new Color(0x7d8597);
            themeButtonBg = new Color(0x2a2f3b);
            themeBorder   = new Color(0x383f4f);
            themeSelectBg = new Color(0x2b5b9e);
            themeSelectFg = Color.WHITE;
            themeHoverBg  = new Color(0x283244);
            themeToggleBtn.setText("☀️ Light Mode");
        } else {
            themeWindowBg = new Color(0xedf0f5);
            themePanelBg  = new Color(0xf7f9fc);
            themeInputBg  = Color.WHITE;
            themeTextFg   = new Color(0x1a1d24);
            themeMutedFg  = new Color(0x8890a0);
            themeButtonBg = new Color(0xe3e7ef);
            themeBorder   = new Color(0xc4cbd8);
            themeSelectBg = new Color(0x3b82f6);
            themeSelectFg = Color.WHITE;
            themeHoverBg  = new Color(0xdbe7fb);
            themeToggleBtn.setText("🌙 Dark Mode");
        }

        StyleConstants.setForeground(normalTextAttr, themeTextFg);
        StyleConstants.setBackground(normalTextAttr, themeInputBg);
        StyleConstants.setBold(normalTextAttr, false);

        StyleConstants.setForeground(grayTagAttr, themeMutedFg);
        StyleConstants.setBackground(grayTagAttr, themeInputBg);
        StyleConstants.setBold(grayTagAttr, false);

        StyleConstants.setForeground(subBoxKeyAttr, dark ? new Color(0x58a6ff) : new Color(0x1d64c8));
        StyleConstants.setBackground(subBoxKeyAttr, themeInputBg);
        StyleConstants.setBold(subBoxKeyAttr, true);

        applyThemeRecursive(getContentPane());

        BioBox selected = boxList.getSelectedValue();
        if (selected != null) {
            updateColorButton(frameColorBtn, selected.frameColor);
            updateColorButton(titleColorBtn, selected.titleColor);
            updateColorButton(contentColorBtn, selected.contentColor);
            updateBgButtonState(selected);
        }
        updatePreviewBgSwatchButtons();

        SwingUtilities.invokeLater(this::highlightEditorSyntax);
        repaint();
    }

    private void updatePreviewBgSwatchButtons() {
        updateColorButton(previewBg1Btn, previewBgColor1);
        updateColorButton(previewBg2Btn, previewBgColor2);
        updateColorButton(previewGlow1Btn, previewGlowColor1);
        updateColorButton(previewGlow2Btn, previewGlowColor2);
        if (previewScroll != null) {
            previewScroll.getViewport().setBackground(previewBgColor1);
        }
        livePreview.repaint();
    }

    private void applyThemeRecursive(Component comp) {
        if (comp == livePreview) return;

        if (comp instanceof JPanel panel) {
            panel.setBackground(panel == getContentPane() ? themeWindowBg : themePanelBg);
            panel.setForeground(themeTextFg);
            styleTitledBorderIfPresent(panel);
        } else if (comp instanceof JSplitPane split) {
            split.setBackground(themeWindowBg);
            split.setBorder(null);
        } else if (comp instanceof JScrollPane sp) {
            sp.setBackground(themePanelBg);
            sp.getViewport().setBackground(sp == quickStatsScroll ? themePanelBg : themeInputBg);
            sp.setBorder(new LineBorder(themeBorder, 1));
        } else if (comp instanceof JLabel lbl) {
            lbl.setForeground(themeTextFg);
        } else if (comp instanceof JCheckBox cb) {
            cb.setBackground(themePanelBg);
            cb.setForeground(themeTextFg);
        } else if (comp instanceof JSlider slider) {
            slider.setBackground(themePanelBg);
            slider.setForeground(themeTextFg);
        } else if (comp instanceof JSpinner spinner) {
            spinner.setBackground(themeInputBg);
            spinner.setForeground(themeTextFg);
            spinner.setBorder(new LineBorder(themeBorder, 1));
            if (spinner.getEditor() instanceof JSpinner.DefaultEditor de) {
                JTextField tf = de.getTextField();
                tf.setBackground(themeInputBg);
                tf.setForeground(themeTextFg);
                tf.setCaretColor(themeTextFg);
                tf.setBorder(new EmptyBorder(2, 5, 2, 5));
            }
            return;
        } else if (comp instanceof JComboBox<?> combo) {
            combo.setBackground(themeInputBg);
            combo.setForeground(themeTextFg);
        } else if (comp instanceof JList<?> list) {
            list.setBackground(themeInputBg);
            list.setForeground(themeTextFg);
            list.setSelectionBackground(themeSelectBg);
            list.setSelectionForeground(themeSelectFg);
        } else if (comp instanceof JTextComponent tc) {
            tc.setBackground(themeInputBg);
            tc.setForeground(themeTextFg);
            tc.setCaretColor(themeTextFg);
            tc.setSelectionColor(themeSelectBg);
            tc.setSelectedTextColor(themeSelectFg);
            if (tc instanceof JTextField) {
                tc.setBorder(new CompoundBorder(new LineBorder(themeBorder, 1), new EmptyBorder(3, 6, 3, 6)));
            }
        } else if (comp instanceof JButton btn) {
            btn.setOpaque(true);
            btn.setContentAreaFilled(true);
            if (!swatchButtons.contains(btn)) {
                btn.setBackground(themeButtonBg);
                btn.setForeground(themeTextFg);
            }
            Insets m = btn.getMargin();
            int padV = (m != null && m.top <= 2) ? 2 : 4;
            int padH = (m != null && m.left <= 6) ? 6 : 10;
            btn.setBorder(new CompoundBorder(new LineBorder(themeBorder, 1), new EmptyBorder(padV, padH, padV, padH)));
        }

        if (comp instanceof Container container) {
            for (Component child : container.getComponents()) {
                applyThemeRecursive(child);
            }
        }
    }

    private void styleTitledBorderIfPresent(JComponent c) {
        Border b = c.getBorder();
        if (b instanceof TitledBorder tb) {
            tb.setTitleColor(themeTextFg);
            tb.setBorder(new LineBorder(themeBorder, 1));
        }
    }

    private class HoverAwareListCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            JLabel lbl = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            lbl.setBorder(new EmptyBorder(4, 6, 4, 6));
            if (isSelected) {
                lbl.setBackground(themeSelectBg);
                lbl.setForeground(themeSelectFg);
            } else if (list == boxList && index == hoveredListIndex) {
                lbl.setBackground(themeHoverBg);
                lbl.setForeground(themeTextFg);
            } else {
                lbl.setBackground(themeInputBg);
                lbl.setForeground(themeTextFg);
            }
            return lbl;
        }
    }

    // ==================== EDITORS (STANDARD, IMAGE, CUSTOMIZABLE STATS) ====================

    private JPanel buildStandardEditor() {
        JPanel wrapper = new JPanel(new BorderLayout(6, 6));
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
        form.add(titleLabel, gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        form.add(titleField, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        form.add(subtitleLabel, gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        form.add(subtitleField, gbc);

        // Extra Link URL field (between Subtitle and Text / HTML) — visible for External Link preset
        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0;
        form.add(linkUrlLabel, gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        linkUrlField.setToolTipText("Destination URL opened when clicking this External Link card");
        form.add(linkUrlField, gbc);

        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0; gbc.anchor = GridBagConstraints.NORTHWEST;
        form.add(new JLabel("Text / HTML:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.weighty = 1.0; gbc.fill = GridBagConstraints.BOTH;
        bodyPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        form.add(new JScrollPane(bodyPane), gbc);

        bodyPane.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) { handleEditorHover(e.getPoint()); }
        });
        bodyPane.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) { clearEditorHover(); }
        });

        wrapper.add(form, BorderLayout.CENTER);

        JPanel toolbarContainer = new JPanel(new GridLayout(2, 1, 2, 2));
        toolbarContainer.setBorder(BorderFactory.createTitledBorder("Janitor AI Rich Text Shortcuts (Tags Gray • Colors Live • Hover Highlights)"));

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));

        row1.add(makeToolBtn("B", "Bold (Ctrl+B)", e -> wrapSelection("<strong>", "</strong>", "bold text")));
        row1.add(makeToolBtn("I", "Italic (Ctrl+I)", e -> wrapSelection("<em>", "</em>", "italic text")));
        row1.add(makeToolBtn("U", "Underline (Ctrl+U)", e -> wrapSelection("<u>", "</u>", "underlined")));
        row1.add(makeToolBtn("S", "Strikethrough (Ctrl+Shift+X)", e -> wrapSelection("<s>", "</s>", "struck")));
        row1.add(makeToolBtn("H1", "Heading 1 (Ctrl+Alt+1)", e -> wrapSelection("<h1>", "</h1>", "Heading 1")));
        row1.add(makeToolBtn("H2", "Heading 2 (Ctrl+Alt+2)", e -> wrapSelection("<h2>", "</h2>", "Heading 2")));
        row1.add(makeToolBtn("H3", "Heading 3 (Ctrl+Alt+3)", e -> wrapSelection("<h3>", "</h3>", "Heading 3")));
        row1.add(makeToolBtn("H6", "Small Text / H6 (Ctrl+Alt+6)", e -> wrapSelection("<h6>", "</h6>", "small note")));
        row1.add(makeToolBtn("Color", "Text Color (Ctrl+Shift+C)", e -> applyInlineTextColor()));

        row2.add(makeToolBtn("Link", "Insert Link (Ctrl+K)", e -> insertLinkPrompt()));
        row2.add(makeToolBtn("Left", "Align Left (Ctrl+Shift+L)", e -> wrapSelection("<p style=\"text-align: left;\">", "</p>", "text")));
        row2.add(makeToolBtn("Center", "Align Center (Ctrl+Shift+E)", e -> wrapSelection("<p style=\"text-align: center;\">", "</p>", "text")));
        row2.add(makeToolBtn("Right", "Align Right (Ctrl+Shift+R)", e -> wrapSelection("<p style=\"text-align: right;\">", "</p>", "text")));
        row2.add(makeToolBtn("• List", "Bullet List (Ctrl+Shift+8)", e -> insertList("ul")));
        row2.add(makeToolBtn("1. List", "Numbered List (Ctrl+Shift+7)", e -> insertList("ol")));
        row2.add(makeToolBtn("Quote", "Blockquote (Ctrl+Shift+B)", e -> wrapSelection("<blockquote>", "</blockquote>", "quote")));
        row2.add(makeToolBtn("Code", "Inline Code (Ctrl+E)", e -> wrapSelection("<code>", "</code>", "code")));
        row2.add(makeToolBtn("HR", "Horizontal Divider", e -> insertAtCaret("<hr>\n")));
        row2.add(makeToolBtn("BR", "Line Break (Shift+Enter)", e -> insertAtCaret("<br>\n")));
        row2.add(makeToolBtn("+ SubBox Key", "Insert ((SUB-BOX:name)) reference", e -> insertSubBoxPrompt()));

        toolbarContainer.add(row1);
        toolbarContainer.add(row2);
        wrapper.add(toolbarContainer, BorderLayout.SOUTH);

        return wrapper;
    }

    private JPanel buildStatsEditor() {
        JPanel container = new JPanel(new BorderLayout(6, 6));

        JPanel headerRow = new JPanel(new GridBagLayout());
        GridBagConstraints hg = new GridBagConstraints();
        hg.insets = new Insets(4, 4, 4, 4);
        hg.fill = GridBagConstraints.HORIZONTAL;

        hg.gridx = 0; hg.gridy = 0; hg.weightx = 0;
        headerRow.add(statHeaderModeLabel, hg);

        JPanel quoteAndSwitch = new JPanel(new BorderLayout(6, 0));
        quoteAndSwitch.add(quoteField, BorderLayout.CENTER);
        statHeaderSwitchBtn.setToolTipText("Toggle between Bold Italic Quote and Standard Title");
        statHeaderSwitchBtn.setFocusable(false);
        quoteAndSwitch.add(statHeaderSwitchBtn, BorderLayout.EAST);

        hg.gridx = 1; hg.weightx = 1.0;
        headerRow.add(quoteAndSwitch, hg);
        container.add(headerRow, BorderLayout.NORTH);

        JPanel quickSection = new JPanel(new BorderLayout());
        quickSection.setBorder(BorderFactory.createTitledBorder("Quick Edit Stats (Values & Bars)"));
        quickStatsScroll = new JScrollPane(quickStatsFormPanel);
        quickStatsScroll.getVerticalScrollBar().setUnitIncrement(14);
        quickSection.add(quickStatsScroll, BorderLayout.CENTER);

        JPanel settingsSection = new JPanel(new BorderLayout(5, 5));

        JPanel listSection = new JPanel(new BorderLayout(4, 4));
        listSection.setBorder(BorderFactory.createTitledBorder("Field Settings — Stat List (Add, Remove, Reorder)"));

        statsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        statsList.setCellRenderer(new HoverAwareListCellRenderer());
        statsList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !isUpdatingStatUI) {
                commitPendingHistory();
                loadSelectedStat();
            }
        });
        listSection.add(new JScrollPane(statsList), BorderLayout.CENTER);

        JPanel statBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        JButton addTextStatBtn = new JButton("+ Text Stat");
        JButton addBarStatBtn = new JButton("+ Bar Stat");
        JButton statUpBtn = new JButton("↑ Up");
        JButton statDownBtn = new JButton("↓ Down");
        JButton removeStatBtn = new JButton("Remove");

        addTextStatBtn.addActionListener(e -> addStatField(new StatField("New Stat", "Value")));
        addBarStatBtn.addActionListener(e -> addStatField(new StatField("New Metric", 50, 0, 100, StatUnit.NONE)));
        statUpBtn.addActionListener(e -> moveSelectedStat(-1));
        statDownBtn.addActionListener(e -> moveSelectedStat(1));
        removeStatBtn.addActionListener(e -> removeSelectedStat());

        statBtns.add(addTextStatBtn);
        statBtns.add(addBarStatBtn);
        statBtns.add(statUpBtn);
        statBtns.add(statDownBtn);
        statBtns.add(removeStatBtn);
        listSection.add(statBtns, BorderLayout.SOUTH);

        settingsSection.add(listSection, BorderLayout.CENTER);

        JPanel inspector = new JPanel(new BorderLayout(4, 4));
        inspector.setBorder(BorderFactory.createTitledBorder("Edit Selected Stat"));

        JPanel topRowForm = new JPanel(new GridBagLayout());
        GridBagConstraints ig = new GridBagConstraints();
        ig.insets = new Insets(2, 4, 2, 4);
        ig.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(topRowForm, ig, 0, "Field Name:", statLabelField);
        addFormRow(topRowForm, ig, 1, "Field Type:", statTypeCombo);
        inspector.add(topRowForm, BorderLayout.NORTH);

        JPanel textCard = new JPanel(new GridBagLayout());
        GridBagConstraints tg = new GridBagConstraints();
        tg.insets = new Insets(3, 4, 3, 4);
        tg.fill = GridBagConstraints.HORIZONTAL;
        addFormRow(textCard, tg, 0, "Text Value:", statTextValueField);
        tg.gridx = 0; tg.gridy = 1; tg.weighty = 1.0;
        textCard.add(new JLabel(), tg);

        JPanel barCard = new JPanel(new GridBagLayout());
        GridBagConstraints bg = new GridBagConstraints();
        bg.insets = new Insets(2, 4, 2, 4);
        bg.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(barCard, bg, 0, "Unit (Auto-Converts):", statUnitCombo);

        statCustomSuffixField.setToolTipText("Optional custom suffix (e.g., %, pts, yrs, °C)");
        statDecimalsCombo.setToolTipText("Decimal places (0, 1, or 2) when no unit is selected");
        customUnitRowPanel.add(statCustomSuffixField);
        customUnitRowPanel.add(new JLabel("Decimals:"));
        customUnitRowPanel.add(statDecimalsCombo);
        bg.gridx = 0; bg.gridy = 1; bg.weightx = 0; bg.weighty = 0;
        barCard.add(customUnitRowLabel, bg);
        bg.gridx = 1; bg.weightx = 1.0;
        barCard.add(customUnitRowPanel, bg);

        JPanel minMaxPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        statMinSpinner.setPreferredSize(new Dimension(78, 23));
        statMaxSpinner.setPreferredSize(new Dimension(78, 23));
        statMinDisplayLbl.setPreferredSize(new Dimension(54, 20));
        statMaxDisplayLbl.setPreferredSize(new Dimension(54, 20));
        minMaxPanel.add(new JLabel("Min:"));
        minMaxPanel.add(statMinSpinner);
        minMaxPanel.add(statMinDisplayLbl);
        minMaxPanel.add(new JLabel("Max:"));
        minMaxPanel.add(statMaxSpinner);
        minMaxPanel.add(statMaxDisplayLbl);
        addFormRow(barCard, bg, 2, "Bar Range:", minMaxPanel);

        JPanel valueRow = new JPanel(new BorderLayout(6, 0));
        JPanel valSpinWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        statValueSpinner.setPreferredSize(new Dimension(76, 23));
        statValueDisplayLbl.setPreferredSize(new Dimension(68, 20));
        statValueDisplayLbl.setFont(statValueDisplayLbl.getFont().deriveFont(Font.BOLD));
        valSpinWrap.add(statValueSpinner);
        valSpinWrap.add(statValueDisplayLbl);
        valueRow.add(statValueSlider, BorderLayout.CENTER);
        valueRow.add(valSpinWrap, BorderLayout.EAST);
        addFormRow(barCard, bg, 3, "Value:", valueRow);

        statDetailCards.add(textCard, "TEXT");
        statDetailCards.add(barCard, "BAR");
        inspector.add(statDetailCards, BorderLayout.CENTER);

        settingsSection.add(inspector, BorderLayout.SOUTH);

        JSplitPane statsSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, quickSection, settingsSection);
        statsSplit.setResizeWeight(0.42);
        container.add(statsSplit, BorderLayout.CENTER);

        return container;
    }

    private void updateStatHeaderModeUI(BioBox box) {
        if (box == null) return;
        if (box.statHeaderIsQuote) {
            statHeaderModeLabel.setText("Quote (Bold Italic):");
            statHeaderSwitchBtn.setText("Quote ⇄ Title");
        } else {
            statHeaderModeLabel.setText("Title (Standard):");
            statHeaderSwitchBtn.setText("Title ⇄ Quote");
        }
    }

    private void rebuildQuickStatsPanel(BioBox box) {
        final int savedScrollY = (quickStatsScroll != null)
                ? quickStatsScroll.getVerticalScrollBar().getValue() : 0;

        quickStatsFormPanel.removeAll();
        quickStatBindings.clear();

        if (box != null && box.style == BoxStyle.CHARACTER_STATS) {
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.insets = new Insets(3, 5, 3, 5);
            gbc.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            for (StatField sf : box.stats) {
                String safeLabel = (sf.label == null || sf.label.isBlank()) ? "[Unnamed]" : sf.label;

                if (sf.type == StatType.VALUE_BAR) {
                    String rangeTag = sf.formatNumber(sf.minValue) + "–" + sf.formatNumber(sf.maxValue);
                    JLabel lbl = new JLabel(safeLabel + " (" + rangeTag + "):");

                    int scale = sf.getSliderScale();
                    int sMin = toSafeSliderInt(sf.minValue * scale);
                    int sMax = Math.max(sMin + 1, toSafeSliderInt(sf.maxValue * scale));
                    int sVal = Math.max(sMin, Math.min(sMax, toSafeSliderInt(sf.numValue * scale)));

                    JSlider slider = new JSlider(sMin, sMax, sVal);
                    int span = sMax - sMin;
                    if (span > 0 && span <= 40) {
                        slider.setMajorTickSpacing(span <= 10 ? 1 : (span <= 25 ? 5 : 10));
                        slider.setPaintTicks(true);
                    }
                    JLabel valLbl = new JLabel(sf.formatNumber(sf.numValue));
                    valLbl.setPreferredSize(new Dimension(74, 20));
                    valLbl.setFont(valLbl.getFont().deriveFont(Font.BOLD));

                    slider.addChangeListener(e -> {
                        if (isUpdatingUI || isUpdatingStatUI) return;
                        int curScale = sf.getSliderScale();
                        sf.numValue = sf.roundToPrecision(slider.getValue() / (double) curScale);
                        valLbl.setText(sf.formatNumber(sf.numValue));
                        if (statsList.getSelectedValue() == sf) {
                            isUpdatingStatUI = true;
                            syncStatBarControls(sf);
                            isUpdatingStatUI = false;
                        }
                        statsList.repaint();
                        boxList.repaint();
                        refreshOutputs();
                        scheduleContinuousHistoryCommit();
                    });

                    JPanel sliderPanel = new JPanel(new BorderLayout(8, 0));
                    sliderPanel.add(slider, BorderLayout.CENTER);
                    sliderPanel.add(valLbl, BorderLayout.EAST);

                    gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0; gbc.weighty = 0;
                    quickStatsFormPanel.add(lbl, gbc);
                    gbc.gridx = 1; gbc.weightx = 1.0;
                    quickStatsFormPanel.add(sliderPanel, gbc);

                    quickStatBindings.put(sf, new QuickStatBinding(slider, valLbl));
                } else {
                    JLabel lbl = new JLabel(safeLabel + ":");
                    JTextField tf = new JTextField(sf.textValue == null ? "" : sf.textValue);
                    tf.getDocument().addDocumentListener(new DocumentListener() {
                        private void sync() {
                            if (isUpdatingUI || isUpdatingStatUI) return;
                            sf.textValue = tf.getText();
                            if (statsList.getSelectedValue() == sf) {
                                isUpdatingStatUI = true;
                                statTextValueField.setText(sf.textValue);
                                isUpdatingStatUI = false;
                            }
                            statsList.repaint();
                            boxList.repaint();
                            refreshOutputs();
                            scheduleContinuousHistoryCommit();
                        }
                        public void insertUpdate(DocumentEvent e) { sync(); }
                        public void removeUpdate(DocumentEvent e) { sync(); }
                        public void changedUpdate(DocumentEvent e) { sync(); }
                    });

                    gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0; gbc.weighty = 0;
                    quickStatsFormPanel.add(lbl, gbc);
                    gbc.gridx = 1; gbc.weightx = 1.0;
                    quickStatsFormPanel.add(tf, gbc);

                    quickStatBindings.put(sf, new QuickStatBinding(tf));
                }
                row++;
            }

            gbc.gridx = 0; gbc.gridy = row; gbc.weighty = 1.0;
            quickStatsFormPanel.add(new JLabel(), gbc);
        }

        if (themePanelBg != null) {
            applyThemeRecursive(quickStatsFormPanel);
        }
        quickStatsFormPanel.revalidate();
        quickStatsFormPanel.repaint();

        if (quickStatsScroll != null) {
            SwingUtilities.invokeLater(() -> {
                JScrollBar bar = quickStatsScroll.getVerticalScrollBar();
                int max = Math.max(0, bar.getMaximum() - bar.getVisibleAmount());
                bar.setValue(Math.min(savedScrollY, max));
            });
        }
    }

    private int toSafeSliderInt(double scaledVal) {
        long r = Math.round(scaledVal);
        if (r > Integer.MAX_VALUE / 2) return Integer.MAX_VALUE / 2;
        if (r < Integer.MIN_VALUE / 2) return Integer.MIN_VALUE / 2;
        return (int) r;
    }

    private void configureSpinnerPrecision(JSpinner spinner, int decimals) {
        double step = switch (decimals) {
            case 1 -> 0.1;
            case 2 -> 0.01;
            default -> 1.0;
        };
        if (spinner.getModel() instanceof SpinnerNumberModel nm) {
            nm.setStepSize(Double.valueOf(step));
        }
        if (spinner.getEditor() instanceof JSpinner.NumberEditor ne) {
            String pattern = switch (decimals) {
                case 1 -> "0.0";
                case 2 -> "0.00";
                default -> "0";
            };
            ne.getFormat().setDecimalFormatSymbols(DecimalFormatSymbols.getInstance(Locale.ROOT));
            ne.getFormat().applyPattern(pattern);
            ne.getTextField().setValue(spinner.getValue());
        }
    }

    private void addStatField(StatField field) {
        BioBox box = boxList.getSelectedValue();
        if (box == null || box.style != BoxStyle.CHARACTER_STATS) return;
        recordDiscreteHistoryChange(() -> {
            box.stats.add(field);
            statsListModel.addElement(field);
            statsList.setSelectedIndex(statsListModel.size() - 1);
            loadSelectedStat();
            rebuildQuickStatsPanel(box);
            boxList.repaint();
            refreshOutputs();
        });
    }

    private void removeSelectedStat() {
        BioBox box = boxList.getSelectedValue();
        int idx = statsList.getSelectedIndex();
        if (box == null || box.style != BoxStyle.CHARACTER_STATS || idx < 0 || idx >= box.stats.size()) return;
        recordDiscreteHistoryChange(() -> {
            box.stats.remove(idx);
            statsListModel.remove(idx);
            if (!statsListModel.isEmpty()) {
                statsList.setSelectedIndex(Math.min(idx, statsListModel.size() - 1));
            }
            loadSelectedStat();
            rebuildQuickStatsPanel(box);
            boxList.repaint();
            refreshOutputs();
        });
    }

    private void moveSelectedStat(int delta) {
        BioBox box = boxList.getSelectedValue();
        int idx = statsList.getSelectedIndex();
        int target = idx + delta;
        if (box == null || box.style != BoxStyle.CHARACTER_STATS
                || idx < 0 || target < 0 || target >= box.stats.size()) return;
        recordDiscreteHistoryChange(() -> {
            StatField sf = box.stats.remove(idx);
            box.stats.add(target, sf);
            statsListModel.remove(idx);
            statsListModel.add(target, sf);
            statsList.setSelectedIndex(target);
            rebuildQuickStatsPanel(box);
            boxList.repaint();
            refreshOutputs();
        });
    }

    private void loadSelectedStat() {
        StatField sf = statsList.getSelectedValue();
        isUpdatingStatUI = true;
        boolean hasSelection = (sf != null);
        statLabelField.setEnabled(hasSelection);
        statTypeCombo.setEnabled(hasSelection);
        statTextValueField.setEnabled(hasSelection);
        statUnitCombo.setEnabled(hasSelection);
        statCustomSuffixField.setEnabled(hasSelection);
        statDecimalsCombo.setEnabled(hasSelection);
        statMinSpinner.setEnabled(hasSelection);
        statMaxSpinner.setEnabled(hasSelection);
        statValueSlider.setEnabled(hasSelection);
        statValueSpinner.setEnabled(hasSelection);

        if (sf != null) {
            statLabelField.setText(sf.label == null ? "" : sf.label);
            statTypeCombo.setSelectedItem(sf.type);
            if (sf.type == StatType.TEXT) {
                statDetailCardLayout.show(statDetailCards, "TEXT");
                statTextValueField.setText(sf.textValue == null ? "" : sf.textValue);
            } else {
                statDetailCardLayout.show(statDetailCards, "BAR");
                statUnitCombo.setSelectedItem(sf.unit);
                boolean isNoneUnit = (sf.unit == StatUnit.NONE);
                customUnitRowLabel.setVisible(isNoneUnit);
                customUnitRowPanel.setVisible(isNoneUnit);
                statCustomSuffixField.setText(sf.customSuffix == null ? "" : sf.customSuffix);
                statDecimalsCombo.setSelectedItem(Integer.valueOf(sf.getEffectiveDecimals()));
                syncStatBarControls(sf);
            }
        } else {
            statLabelField.setText("");
            statTextValueField.setText("");
        }
        isUpdatingStatUI = false;
    }

    private void syncStatBarControls(StatField sf) {
        int dec = sf.getEffectiveDecimals();
        int scale = sf.getSliderScale();

        configureSpinnerPrecision(statMinSpinner, dec);
        configureSpinnerPrecision(statMaxSpinner, dec);
        configureSpinnerPrecision(statValueSpinner, dec);

        statMinSpinner.setValue(Double.valueOf(sf.minValue));
        statMaxSpinner.setValue(Double.valueOf(sf.maxValue));
        statValueSpinner.setValue(Double.valueOf(sf.numValue));

        int sMin = toSafeSliderInt(sf.minValue * scale);
        int sMax = Math.max(sMin + 1, toSafeSliderInt(sf.maxValue * scale));
        int sVal = Math.max(sMin, Math.min(sMax, toSafeSliderInt(sf.numValue * scale)));
        statValueSlider.setMinimum(sMin);
        statValueSlider.setMaximum(sMax);
        statValueSlider.setValue(sVal);

        if (sf.unit == StatUnit.FEET_INCHES) {
            statMinDisplayLbl.setText("(" + sf.formatNumber(sf.minValue) + ")");
            statMaxDisplayLbl.setText("(" + sf.formatNumber(sf.maxValue) + ")");
        } else if (sf.unit == StatUnit.NONE) {
            String suf = (sf.customSuffix == null) ? "" : sf.customSuffix.trim();
            statMinDisplayLbl.setText(suf);
            statMaxDisplayLbl.setText(suf);
        } else {
            statMinDisplayLbl.setText(sf.unit.suffix);
            statMaxDisplayLbl.setText(sf.unit.suffix);
        }
        statValueDisplayLbl.setText(sf.formatNumber(sf.numValue));
    }

    private void updateSelectedStatLabel() {
        if (isUpdatingUI || isUpdatingStatUI) return;
        StatField sf = statsList.getSelectedValue();
        BioBox box = boxList.getSelectedValue();
        if (sf == null) return;
        sf.label = statLabelField.getText();
        rebuildQuickStatsPanel(box);
        statsList.repaint();
        boxList.repaint();
        refreshOutputs();
        scheduleContinuousHistoryCommit();
    }

    private void updateSelectedStatTextValue() {
        if (isUpdatingUI || isUpdatingStatUI) return;
        StatField sf = statsList.getSelectedValue();
        if (sf == null || sf.type != StatType.TEXT) return;
        sf.textValue = statTextValueField.getText();
        QuickStatBinding binding = quickStatBindings.get(sf);
        if (binding != null && binding.textField != null) {
            isUpdatingStatUI = true;
            binding.textField.setText(sf.textValue);
            isUpdatingStatUI = false;
        }
        statsList.repaint();
        boxList.repaint();
        refreshOutputs();
        scheduleContinuousHistoryCommit();
    }

    private void updateSelectedStatCustomSuffix() {
        if (isUpdatingUI || isUpdatingStatUI) return;
        StatField sf = statsList.getSelectedValue();
        BioBox box = boxList.getSelectedValue();
        if (sf == null || sf.type != StatType.VALUE_BAR || sf.unit != StatUnit.NONE) return;
        sf.customSuffix = statCustomSuffixField.getText();
        isUpdatingStatUI = true;
        syncStatBarControls(sf);
        isUpdatingStatUI = false;
        rebuildQuickStatsPanel(box);
        statsList.repaint();
        boxList.repaint();
        refreshOutputs();
        scheduleContinuousHistoryCommit();
    }

    private void updateSelectedStatBarValues(boolean fromSlider, boolean rangeEdited) {
        if (isUpdatingUI || isUpdatingStatUI) return;
        StatField sf = statsList.getSelectedValue();
        BioBox box = boxList.getSelectedValue();
        if (sf == null || sf.type != StatType.VALUE_BAR) return;

        isUpdatingStatUI = true;
        int scale = sf.getSliderScale();
        double step = sf.getStepSize();

        double min = sf.roundToPrecision(((Number) statMinSpinner.getValue()).doubleValue());
        double max = sf.roundToPrecision(((Number) statMaxSpinner.getValue()).doubleValue());
        if (max <= min) {
            max = sf.roundToPrecision(min + step);
            statMaxSpinner.setValue(Double.valueOf(max));
        }
        double val = fromSlider
                ? sf.roundToPrecision(statValueSlider.getValue() / (double) scale)
                : sf.roundToPrecision(((Number) statValueSpinner.getValue()).doubleValue());
        val = sf.roundToPrecision(Math.max(min, Math.min(max, val)));

        boolean rangeChanged = (Double.compare(sf.minValue, min) != 0 || Double.compare(sf.maxValue, max) != 0);
        sf.minValue = min;
        sf.maxValue = max;
        sf.numValue = val;

        syncStatBarControls(sf);

        if (rangeEdited || rangeChanged) {
            rebuildQuickStatsPanel(box);
        } else {
            QuickStatBinding binding = quickStatBindings.get(sf);
            if (binding != null && binding.slider != null) {
                binding.slider.setValue(toSafeSliderInt(sf.numValue * scale));
                binding.valueLabel.setText(sf.formatNumber(sf.numValue));
            }
        }
        isUpdatingStatUI = false;

        statsList.repaint();
        boxList.repaint();
        refreshOutputs();
        scheduleContinuousHistoryCommit();
    }

    private void handleEditorHover(Point pt) {
        if (currentEditorSpans.isEmpty()) {
            clearEditorHover();
            return;
        }
        int pos = bodyPane.viewToModel2D(pt);
        if (pos < 0 || pos >= bodyPane.getDocument().getLength()) {
            clearEditorHover();
            return;
        }

        BodyElementSpan best = null;
        int bestLen = Integer.MAX_VALUE;
        for (BodyElementSpan span : currentEditorSpans) {
            if (pos >= span.start && pos < span.end) {
                int len = span.end - span.start;
                if (len < bestLen) {
                    best = span;
                    bestLen = len;
                }
            }
        }

        if (best == null) {
            clearEditorHover();
            return;
        }

        int newSubId = -1;
        if (best.subBoxKey != null) {
            BioBox sub = findSubBoxByName(best.subBoxKey);
            if (sub != null) newSubId = sub.id;
        }

        if (best.segId != hoveredEditorSegmentId || newSubId != hoveredEditorSubBoxId) {
            hoveredEditorSegmentId = best.segId;
            hoveredEditorSubBoxId = newSubId;
            applyEditorFieldHighlight(best.start, best.end);
            livePreview.repaint();
        }
    }

    private void applyEditorFieldHighlight(int start, int end) {
        Highlighter hl = bodyPane.getHighlighter();
        if (editorHoverHighlightTag != null) {
            hl.removeHighlight(editorHoverHighlightTag);
            editorHoverHighlightTag = null;
        }
        int docLen = bodyPane.getDocument().getLength();
        int safeStart = Math.max(0, Math.min(start, docLen));
        int safeEnd = Math.max(safeStart, Math.min(end, docLen));
        if (safeEnd > safeStart) {
            try {
                Color hlColor = darkMode ? new Color(56, 189, 248, 55) : new Color(37, 99, 235, 42);
                editorHoverHighlightTag = hl.addHighlight(safeStart, safeEnd,
                        new DefaultHighlighter.DefaultHighlightPainter(hlColor));
            } catch (BadLocationException ignored) {}
        }
    }

    private void clearEditorHover() {
        boolean changed = (hoveredEditorSegmentId != -1 || hoveredEditorSubBoxId != -1 || editorHoverHighlightTag != null);
        hoveredEditorSegmentId = -1;
        hoveredEditorSubBoxId = -1;
        if (editorHoverHighlightTag != null) {
            bodyPane.getHighlighter().removeHighlight(editorHoverHighlightTag);
            editorHoverHighlightTag = null;
        }
        if (changed) livePreview.repaint();
    }

    private JPanel buildImageEditor() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 4, 6, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(form, gbc, 0, "List Label:", imageLabelField);

        JPanel urlRow = new JPanel(new BorderLayout(6, 0));
        urlRow.add(imageUrlField, BorderLayout.CENTER);
        JButton browseBtn = new JButton("Browse File...");
        browseBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("Images (PNG, JPG, GIF)", "png", "jpg", "jpeg", "gif"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File f = chooser.getSelectedFile();
                recordDiscreteHistoryChange(() -> imageUrlField.setText(f.toURI().toString()));
            }
        });
        urlRow.add(browseBtn, BorderLayout.EAST);
        addFormRow(form, gbc, 1, "Image URL:", urlRow);

        addFormRow(form, gbc, 2, "Alt Text:", imageAltField);

        JPanel optRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        optRow.add(imageRoundedCheck);
        addFormRow(form, gbc, 3, "Style:", optRow);

        JLabel tip = new JLabel("<html><i>Tip: Images automatically fit preview width and appear on their own line.<br>For Janitor AI, use a hosted https:// image URL.</i></html>");
        gbc.gridx = 1; gbc.gridy = 4; gbc.weighty = 1.0; gbc.anchor = GridBagConstraints.NORTHWEST;
        form.add(tip, gbc);

        return form;
    }

    private JButton makeToolBtn(String label, String tooltip, ActionListener listener) {
        JButton btn = new JButton(label);
        btn.setToolTipText(tooltip);
        btn.setMargin(new Insets(2, 6, 2, 6));
        btn.setFocusable(false);
        btn.addActionListener(listener);
        return btn;
    }

    private void installRichTextShortcuts() {
        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        InputMap im = bodyPane.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = bodyPane.getActionMap();

        bindShortcut(im, am, "rt-bold", KeyStroke.getKeyStroke(KeyEvent.VK_B, menuMask),
                () -> wrapSelection("<strong>", "</strong>", "bold text"));
        bindShortcut(im, am, "rt-italic", KeyStroke.getKeyStroke(KeyEvent.VK_I, menuMask),
                () -> wrapSelection("<em>", "</em>", "italic text"));
        bindShortcut(im, am, "rt-underline", KeyStroke.getKeyStroke(KeyEvent.VK_U, menuMask),
                () -> wrapSelection("<u>", "</u>", "underlined"));
        bindShortcut(im, am, "rt-strike", KeyStroke.getKeyStroke(KeyEvent.VK_X, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> wrapSelection("<s>", "</s>", "struck"));

        bindShortcut(im, am, "rt-h1", KeyStroke.getKeyStroke(KeyEvent.VK_1, menuMask | InputEvent.ALT_DOWN_MASK),
                () -> wrapSelection("<h1>", "</h1>", "Heading 1"));
        bindShortcut(im, am, "rt-h2", KeyStroke.getKeyStroke(KeyEvent.VK_2, menuMask | InputEvent.ALT_DOWN_MASK),
                () -> wrapSelection("<h2>", "</h2>", "Heading 2"));
        bindShortcut(im, am, "rt-h3", KeyStroke.getKeyStroke(KeyEvent.VK_3, menuMask | InputEvent.ALT_DOWN_MASK),
                () -> wrapSelection("<h3>", "</h3>", "Heading 3"));
        bindShortcut(im, am, "rt-h6", KeyStroke.getKeyStroke(KeyEvent.VK_6, menuMask | InputEvent.ALT_DOWN_MASK),
                () -> wrapSelection("<h6>", "</h6>", "small note"));

        bindShortcut(im, am, "rt-color", KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask | InputEvent.SHIFT_DOWN_MASK),
                this::applyInlineTextColor);
        bindShortcut(im, am, "rt-link", KeyStroke.getKeyStroke(KeyEvent.VK_K, menuMask),
                this::insertLinkPrompt);

        bindShortcut(im, am, "rt-left", KeyStroke.getKeyStroke(KeyEvent.VK_L, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> wrapSelection("<p style=\"text-align: left;\">", "</p>", "text"));
        bindShortcut(im, am, "rt-center", KeyStroke.getKeyStroke(KeyEvent.VK_E, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> wrapSelection("<p style=\"text-align: center;\">", "</p>", "text"));
        bindShortcut(im, am, "rt-right", KeyStroke.getKeyStroke(KeyEvent.VK_R, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> wrapSelection("<p style=\"text-align: right;\">", "</p>", "text"));

        bindShortcut(im, am, "rt-ul", KeyStroke.getKeyStroke(KeyEvent.VK_8, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> insertList("ul"));
        bindShortcut(im, am, "rt-ol", KeyStroke.getKeyStroke(KeyEvent.VK_7, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> insertList("ol"));
        bindShortcut(im, am, "rt-quote", KeyStroke.getKeyStroke(KeyEvent.VK_B, menuMask | InputEvent.SHIFT_DOWN_MASK),
                () -> wrapSelection("<blockquote>", "</blockquote>", "quote"));
        bindShortcut(im, am, "rt-code", KeyStroke.getKeyStroke(KeyEvent.VK_E, menuMask),
                () -> wrapSelection("<code>", "</code>", "code"));
        bindShortcut(im, am, "rt-br", KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK),
                () -> insertAtCaret("<br>\n"));
    }

    private void bindShortcut(InputMap im, ActionMap am, String key, KeyStroke ks, Runnable action) {
        im.put(ks, key);
        am.put(key, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }

    private void insertAtCaret(String text) {
        commitPendingHistory();
        try {
            int pos = bodyPane.getCaretPosition();
            bodyPane.getDocument().insertString(pos, text, null);
        } catch (BadLocationException ignored) {}
        commitPendingHistory();
        bodyPane.requestFocusInWindow();
    }

    private void wrapSelection(String open, String close, String placeholder) {
        commitPendingHistory();
        String selected = bodyPane.getSelectedText();
        if (selected != null && !selected.isEmpty()) {
            bodyPane.replaceSelection(open + selected + close);
        } else {
            int pos = bodyPane.getCaretPosition();
            try {
                bodyPane.getDocument().insertString(pos, open + placeholder + close, null);
                bodyPane.select(pos + open.length(), pos + open.length() + placeholder.length());
            } catch (BadLocationException ignored) {}
        }
        commitPendingHistory();
        bodyPane.requestFocusInWindow();
    }

    private void applyInlineTextColor() {
        Color chosen = JColorChooser.showDialog(this, "Choose Text Color", new Color(0x3898ff));
        if (chosen != null) {
            wrapSelection("<span style=\"color: " + toHex(chosen) + ";\">", "</span>", "colored text");
        }
    }

    private void insertLinkPrompt() {
        String url = JOptionPane.showInputDialog(this, "Enter URL:", "https://");
        if (url != null && !url.isBlank()) {
            String open = "<a rel=\"noopener noreferrer\" href=\"" + url.trim() + "\" target=\"_blank\">";
            wrapSelection(open, "</a>", "Link Text");
        }
    }

    private void insertSubBoxPrompt() {
        List<String> subNames = new ArrayList<>();
        for (int i = 0; i < boxListModel.size(); i++) {
            BioBox b = boxListModel.get(i);
            if (b.isSubBox && b.subBoxName != null && !b.subBoxName.isBlank()) subNames.add(b.subBoxName);
        }
        String chosen;
        if (subNames.isEmpty()) {
            chosen = JOptionPane.showInputDialog(this, "Enter sub-box name (create one via '+ Sub Box'):", "SubBox1");
        } else {
            Object sel = JOptionPane.showInputDialog(
                    this, "Choose a sub-box to embed:", "Insert Sub-Box Key",
                    JOptionPane.PLAIN_MESSAGE, null, subNames.toArray(), subNames.get(0));
            chosen = (sel != null) ? sel.toString() : null;
        }
        if (chosen != null && !chosen.isBlank()) {
            insertAtCaret("\n((SUB-BOX:" + chosen.trim() + "))\n");
        }
    }

    private void insertList(String tag) {
        commitPendingHistory();
        String selected = bodyPane.getSelectedText();
        StringBuilder sb = new StringBuilder("<" + tag + ">\n");
        if (selected != null && !selected.isBlank()) {
            for (String line : selected.split("\\r?\\n")) {
                if (!line.isBlank()) sb.append("<li>").append(line.trim()).append("</li>\n");
            }
            sb.append("</").append(tag).append(">");
            bodyPane.replaceSelection(sb.toString());
        } else {
            sb.append("<li>Item 1</li>\n<li>Item 2</li>\n</").append(tag).append(">");
            try {
                bodyPane.getDocument().insertString(bodyPane.getCaretPosition(), sb.toString(), null);
            } catch (BadLocationException ignored) {}
        }
        commitPendingHistory();
        bodyPane.requestFocusInWindow();
    }

    // ==================== SYNTAX HIGHLIGHTING (GRAY TAGS + LIVE COLORED TEXT) ====================

    private record TagColorFrame(String tagName, Color color) {}

    private static final Set<String> VOID_HTML_TAGS = Set.of(
            "br", "hr", "img", "input", "meta", "link", "area", "base", "col", "embed", "source", "wbr"
    );

    private void highlightEditorSyntax() {
        if (isHighlighting) return;
        StyledDocument doc = bodyPane.getStyledDocument();
        int len = doc.getLength();
        if (len == 0) return;

        isHighlighting = true;
        try {
            String text = doc.getText(0, len);
            doc.setCharacterAttributes(0, len, normalTextAttr, true);

            Deque<TagColorFrame> colorStack = new ArrayDeque<>();
            Pattern tokenPat = Pattern.compile("(?s)<[^>]+>|&[a-zA-Z0-9#]+;|\\(\\(SUB-BOX:[^)]+\\)\\)");
            Matcher m = tokenPat.matcher(text);

            int cursor = 0;
            while (m.find()) {
                if (m.start() > cursor) {
                    Color activeColor = findActiveStackColor(colorStack);
                    if (activeColor != null) {
                        doc.setCharacterAttributes(cursor, m.start() - cursor, makeColoredTextAttr(activeColor), true);
                    }
                }

                String tok = m.group();
                int tokLen = m.end() - m.start();

                if (tok.startsWith("((SUB-BOX:")) {
                    doc.setCharacterAttributes(m.start(), tokLen, subBoxKeyAttr, true);
                } else if (tok.startsWith("&")) {
                    doc.setCharacterAttributes(m.start(), tokLen, grayTagAttr, true);
                } else {
                    doc.setCharacterAttributes(m.start(), tokLen, grayTagAttr, true);

                    if (tok.startsWith("</")) {
                        Matcher closeM = Pattern.compile("(?i)^</\\s*([a-z0-9]+)").matcher(tok);
                        if (closeM.find()) popColorFrame(colorStack, closeM.group(1).toLowerCase(Locale.ROOT));
                    } else if (!tok.startsWith("<!") && !tok.endsWith("/>")) {
                        Matcher openM = Pattern.compile("(?is)^<\\s*([a-z0-9]+)([^>]*)>").matcher(tok);
                        if (openM.find()) {
                            String tagName = openM.group(1).toLowerCase(Locale.ROOT);
                            if (!VOID_HTML_TAGS.contains(tagName)) {
                                String attrs = openM.group(2);
                                Color tagColor = null;
                                String styleVal = extractAttr(attrs, "style");
                                if (styleVal != null) {
                                    String colorCss = extractCssProperty(styleVal, "color");
                                    if (colorCss != null) tagColor = parseFirstColor(colorCss, null);
                                }
                                if (tagColor == null && "font".equals(tagName)) {
                                    String fontCol = extractAttr(attrs, "color");
                                    if (fontCol != null) tagColor = parseFirstColor(fontCol, null);
                                }
                                colorStack.push(new TagColorFrame(tagName, tagColor));
                            }
                        }
                    }
                }
                cursor = m.end();
            }

            if (cursor < len) {
                Color activeColor = findActiveStackColor(colorStack);
                if (activeColor != null) {
                    doc.setCharacterAttributes(cursor, len - cursor, makeColoredTextAttr(activeColor), true);
                }
            }
        } catch (BadLocationException ignored) {
        } finally {
            isHighlighting = false;
        }
    }

    private Color findActiveStackColor(Deque<TagColorFrame> stack) {
        for (TagColorFrame frame : stack) if (frame.color != null) return frame.color;
        return null;
    }

    private void popColorFrame(Deque<TagColorFrame> stack, String closeTag) {
        boolean found = false;
        for (TagColorFrame f : stack) {
            if (f.tagName.equals(closeTag)) { found = true; break; }
        }
        if (!found) return;
        while (!stack.isEmpty()) {
            TagColorFrame popped = stack.pop();
            if (popped.tagName.equals(closeTag)) break;
        }
    }

    private SimpleAttributeSet makeColoredTextAttr(Color fg) {
        SimpleAttributeSet attr = new SimpleAttributeSet();
        StyleConstants.setForeground(attr, fg);
        double lumFg = 0.299 * fg.getRed() + 0.587 * fg.getGreen() + 0.114 * fg.getBlue();
        double lumBg = 0.299 * themeInputBg.getRed() + 0.587 * themeInputBg.getGreen() + 0.114 * themeInputBg.getBlue();
        if (Math.abs(lumFg - lumBg) < 42) {
            StyleConstants.setBackground(attr, darkMode ? new Color(0x3a404f) : new Color(0x282c36));
        } else {
            StyleConstants.setBackground(attr, themeInputBg);
        }
        return attr;
    }

    private String getBodyPaneText() {
        Document doc = bodyPane.getDocument();
        try { return doc.getText(0, doc.getLength()); }
        catch (BadLocationException e) { return bodyPane.getText(); }
    }

    private void addFormRow(JPanel panel, GridBagConstraints gbc, int row, String label, Component comp) {
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0; gbc.weighty = 0; gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(new JLabel(label), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        panel.add(comp, gbc);
    }

    // ==================== CUSTOM TRANSLUCENT PREVIEW + HOVER HIGHLIGHT + SCALED IMAGES ====================

    private class PreviewEditorPane extends JEditorPane {
        @Override
        public String getToolTipText(MouseEvent event) { return null; }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            int w = getWidth();
            int h = getHeight();
            GradientPaint gp = new GradientPaint(0, 0, previewBgColor1, w, h, previewBgColor2);
            g2.setPaint(gp);
            g2.fillRect(0, 0, w, h);

            g2.setColor(new Color(previewGlowColor1.getRed(), previewGlowColor1.getGreen(), previewGlowColor1.getBlue(), 42));
            g2.fillOval(-50, 30, Math.max(260, w / 2), Math.max(260, w / 2));
            g2.setColor(new Color(previewGlowColor2.getRed(), previewGlowColor2.getGreen(), previewGlowColor2.getBlue(), 34));
            g2.fillOval(Math.max(80, w / 2 - 40), Math.max(140, h / 3), Math.max(280, w / 2), Math.max(280, w / 2));

            double avgLum = 0.5 * (
                    0.299 * previewBgColor1.getRed() + 0.587 * previewBgColor1.getGreen() + 0.114 * previewBgColor1.getBlue()
                  + 0.299 * previewBgColor2.getRed() + 0.587 * previewBgColor2.getGreen() + 0.114 * previewBgColor2.getBlue()
            );
            g2.setColor(avgLum > 160 ? new Color(0, 0, 0, 10) : new Color(255, 255, 255, 8));
            for (int x = -h; x < w; x += 26) g2.drawLine(x, 0, x + h, h);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private record PreviewMeta(int boxId, int segId, Color bgColor) {}

    private PreviewMeta parsePreviewMeta(AttributeSet attrs) {
        int boxId = -1;
        int segId = -1;
        Color bg = null;
        Object rawTitle = attrs.getAttribute(HTML.Attribute.TITLE);
        if (rawTitle != null) {
            for (String part : rawTitle.toString().split("\\|")) {
                if (part.startsWith("id:")) {
                    try { boxId = Integer.parseInt(part.substring(3).trim()); } catch (NumberFormatException ignored) {}
                } else if (part.startsWith("seg:")) {
                    try { segId = Integer.parseInt(part.substring(4).trim()); } catch (NumberFormatException ignored) {}
                } else if (part.startsWith("bg:")) {
                    bg = parsePreviewRgbaTag(part);
                }
            }
        }
        return new PreviewMeta(boxId, segId, bg);
    }

    private Set<Integer> extractAllSegIds(AttributeSet attrs) {
        Set<Integer> ids = collectSegIdsFromTitleObj(attrs.getAttribute(HTML.Attribute.TITLE), null);
        Enumeration<?> names = attrs.getAttributeNames();
        while (names.hasMoreElements()) {
            Object key = names.nextElement();
            Object val = attrs.getAttribute(key);
            if (val instanceof AttributeSet subAttrs) {
                ids = collectSegIdsFromTitleObj(subAttrs.getAttribute(HTML.Attribute.TITLE), ids);
            }
        }
        return ids == null ? Collections.emptySet() : ids;
    }

    private Set<Integer> collectSegIdsFromTitleObj(Object titleObj, Set<Integer> acc) {
        if (titleObj == null) return acc;
        for (String part : titleObj.toString().split("\\|")) {
            if (part.startsWith("seg:")) {
                try {
                    int id = Integer.parseInt(part.substring(4).trim());
                    if (acc == null) acc = new HashSet<>();
                    acc.add(id);
                } catch (NumberFormatException ignored) {}
            }
        }
        return acc;
    }

    private boolean isMetaHighlighted(PreviewMeta meta) {
        if (meta.boxId >= 0 && (meta.boxId == hoveredListBoxId || meta.boxId == hoveredEditorSubBoxId)) return true;
        return meta.segId >= 0 && meta.segId == hoveredEditorSegmentId;
    }

    private void paintHighlightOverlay(Graphics g, Shape allocation) {
        Rectangle r = (allocation instanceof Rectangle) ? (Rectangle) allocation : allocation.getBounds();
        if (r.width <= 0 || r.height <= 0) return;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(new Color(56, 189, 248, 42));
        g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);
        g2.setColor(new Color(56, 189, 248, 235));
        g2.setStroke(new BasicStroke(2f));
        g2.drawRoundRect(r.x + 1, r.y + 1, Math.max(1, r.width - 2), Math.max(1, r.height - 2), 8, 8);
        g2.dispose();
    }

    private boolean isBlockTag(Object tag) {
        return tag == HTML.Tag.DIV || tag == HTML.Tag.P || tag == HTML.Tag.LI
                || tag == HTML.Tag.UL || tag == HTML.Tag.OL || tag == HTML.Tag.BLOCKQUOTE
                || tag == HTML.Tag.H1 || tag == HTML.Tag.H2 || tag == HTML.Tag.H3
                || tag == HTML.Tag.H4 || tag == HTML.Tag.H5 || tag == HTML.Tag.H6
                || tag == HTML.Tag.TABLE || tag == HTML.Tag.TR || tag == HTML.Tag.TD || tag == HTML.Tag.TH;
    }

    private boolean isParagraphTag(Object tag) {
        return tag == HTML.Tag.P || tag == HTML.Tag.IMPLIED
                || tag == HTML.Tag.H1 || tag == HTML.Tag.H2 || tag == HTML.Tag.H3
                || tag == HTML.Tag.H4 || tag == HTML.Tag.H5 || tag == HTML.Tag.H6;
    }

    private boolean isSafeParagraphElement(Element elem) {
        Element parent = elem.getParentElement();
        while (parent != null) {
            Object pName = parent.getAttributes().getAttribute(StyleConstants.NameAttribute);
            if (isParagraphTag(pName)) return false;
            parent = parent.getParentElement();
        }
        for (int i = 0; i < elem.getElementCount(); i++) {
            Object cName = elem.getElement(i).getAttributes().getAttribute(StyleConstants.NameAttribute);
            if (isBlockTag(cName)) return false;
        }
        return true;
    }

    private class CustomPreviewEditorKit extends HTMLEditorKit {
        private final ViewFactory factory = new CustomPreviewHTMLFactory();
        @Override public ViewFactory getViewFactory() { return factory; }
    }

    private class CustomPreviewHTMLFactory extends HTMLEditorKit.HTMLFactory {
        @Override
        public View create(Element elem) {
            AttributeSet attrs = elem.getAttributes();
            Object name = attrs.getAttribute(StyleConstants.NameAttribute);
            if (name == HTML.Tag.IMG) return new FitWidthImageView(elem, parsePreviewMeta(attrs));
            if (name == HTML.Tag.DIV || name == HTML.Tag.BLOCKQUOTE || name == HTML.Tag.LI) {
                PreviewMeta meta = parsePreviewMeta(attrs);
                if (meta.boxId >= 0 || meta.segId >= 0 || meta.bgColor != null) {
                    return new HighlightableBlockView(elem, meta);
                }
            }
            if (name == HTML.Tag.P || name == HTML.Tag.H1 || name == HTML.Tag.H2 || name == HTML.Tag.H3
                    || name == HTML.Tag.H4 || name == HTML.Tag.H5 || name == HTML.Tag.H6) {
                PreviewMeta meta = parsePreviewMeta(attrs);
                if ((meta.boxId >= 0 || meta.segId >= 0 || meta.bgColor != null) && isSafeParagraphElement(elem)) {
                    return new HighlightableParagraphView(elem, meta);
                }
            }
            if (name == HTML.Tag.CONTENT) {
                Set<Integer> segIds = extractAllSegIds(attrs);
                if (!segIds.isEmpty()) return new HighlightableInlineView(elem, segIds);
            }
            return super.create(elem);
        }
    }

    private static Color parsePreviewRgbaTag(String tag) {
        try {
            String[] parts = tag.substring(3).split(",");
            if (parts.length == 4) {
                return new Color(
                        Math.max(0, Math.min(255, Integer.parseInt(parts[0].trim()))),
                        Math.max(0, Math.min(255, Integer.parseInt(parts[1].trim()))),
                        Math.max(0, Math.min(255, Integer.parseInt(parts[2].trim()))),
                        Math.max(0, Math.min(255, Integer.parseInt(parts[3].trim())))
                );
            }
        } catch (NumberFormatException ignored) {}
        return null;
    }

    private class HighlightableBlockView extends BlockView {
        private final PreviewMeta meta;
        HighlightableBlockView(Element elem, PreviewMeta meta) {
            super(elem, View.Y_AXIS);
            this.meta = meta;
        }
        @Override
        public void paint(Graphics g, Shape allocation) {
            if (meta.bgColor != null) {
                Rectangle r = (allocation instanceof Rectangle) ? (Rectangle) allocation : allocation.getBounds();
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(meta.bgColor);
                g2.fillRect(r.x, r.y, r.width, r.height);
                g2.dispose();
            }
            super.paint(g, allocation);
            if (isMetaHighlighted(meta)) paintHighlightOverlay(g, allocation);
        }
    }

    private class HighlightableParagraphView extends javax.swing.text.html.ParagraphView {
        private final PreviewMeta meta;
        HighlightableParagraphView(Element elem, PreviewMeta meta) {
            super(elem);
            this.meta = meta;
        }
        @Override
        public void paint(Graphics g, Shape allocation) {
            super.paint(g, allocation);
            if (isMetaHighlighted(meta)) paintHighlightOverlay(g, allocation);
        }
    }

    private class HighlightableInlineView extends InlineView {
        private final Set<Integer> segIds;
        HighlightableInlineView(Element elem, Set<Integer> segIds) {
            super(elem);
            this.segIds = segIds;
        }
        @Override
        public void paint(Graphics g, Shape allocation) {
            boolean hl = (hoveredEditorSegmentId >= 0 && segIds.contains(hoveredEditorSegmentId));
            if (hl) {
                Rectangle r = (allocation instanceof Rectangle) ? (Rectangle) allocation : allocation.getBounds();
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(new Color(56, 189, 248, 70));
                g2.fillRoundRect(r.x - 1, r.y, r.width + 2, r.height, 4, 4);
                g2.dispose();
            }
            super.paint(g, allocation);
            if (hl) {
                Rectangle r = (allocation instanceof Rectangle) ? (Rectangle) allocation : allocation.getBounds();
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(new Color(56, 189, 248, 220));
                g2.drawRoundRect(r.x - 1, r.y, r.width + 1, Math.max(1, r.height - 1), 4, 4);
                g2.dispose();
            }
        }
    }

    private class FitWidthImageView extends ImageView {
        private final PreviewMeta meta;
        FitWidthImageView(Element elem, PreviewMeta meta) {
            super(elem);
            this.meta = meta;
            setLoadsSynchronously(false);
        }
        private Dimension getScaledSize() {
            int availW = livePreview.getParent() != null ? livePreview.getParent().getWidth() : livePreview.getWidth();
            int maxW = Math.max(120, (availW > 0 ? availW : 420) - 84);
            Image img = getImage();
            if (img == null) return new Dimension(Math.min(180, maxW), 80);
            int iw = img.getWidth(null);
            int ih = img.getHeight(null);
            if (iw <= 0 || ih <= 0) return new Dimension(Math.min(180, maxW), 80);
            if (iw <= maxW) return new Dimension(iw, ih);
            return new Dimension(maxW, Math.max(1, (int) Math.round(ih * ((double) maxW / iw))));
        }
        @Override public float getPreferredSpan(int axis) { Dimension d = getScaledSize(); return axis == View.X_AXIS ? d.width : d.height; }
        @Override public float getMinimumSpan(int axis) { return getPreferredSpan(axis); }
        @Override public float getMaximumSpan(int axis) { return getPreferredSpan(axis); }
        @Override
        public void paint(Graphics g, Shape a) {
            Image img = getImage();
            Rectangle r = (a instanceof Rectangle) ? (Rectangle) a : a.getBounds();
            Dimension d = getScaledSize();
            if (img == null || img.getWidth(null) <= 0 || img.getHeight(null) <= 0) {
                super.paint(g, a);
            } else {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g2.drawImage(img, r.x, r.y, d.width, d.height, livePreview);
                g2.dispose();
            }
            if (meta != null && isMetaHighlighted(meta)) {
                paintHighlightOverlay(g, new Rectangle(r.x, r.y, d.width, d.height));
            }
        }
    }

    // ==================== HTML IMPORT DIALOG & NESTED PARSER ====================

    private void showImportHtmlDialog() {
        JDialog dialog = new JDialog(this, "Import Janitor AI HTML", true);
        dialog.setSize(700, 500);
        dialog.setLocationRelativeTo(this);
        dialog.setLayout(new BorderLayout(8, 8));

        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(new EmptyBorder(10, 10, 10, 10));

        JLabel info = new JLabel("Paste a character's HTML bio below. Boxes, stacked sub-boxes, links, custom stats, images, and rich text will be detected:");
        content.add(info, BorderLayout.NORTH);

        JTextArea importArea = new JTextArea();
        importArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        importArea.setLineWrap(true);
        importArea.setWrapStyleWord(true);
        content.add(new JScrollPane(importArea), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        JCheckBox replaceCheck = new JCheckBox("Replace existing elements (uncheck to append)", true);
        bottom.add(replaceCheck, BorderLayout.WEST);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton cancelBtn = new JButton("Cancel");
        JButton confirmBtn = new JButton("Import HTML");
        confirmBtn.setFont(confirmBtn.getFont().deriveFont(Font.BOLD));

        cancelBtn.addActionListener(e -> dialog.dispose());
        confirmBtn.addActionListener(e -> {
            String html = importArea.getText();
            if (html == null || html.isBlank()) {
                JOptionPane.showMessageDialog(dialog, "Please paste some HTML first.");
                return;
            }
            Set<String> usedSubNames = new HashSet<>();
            if (!replaceCheck.isSelected()) {
                for (int i = 0; i < boxListModel.size(); i++) {
                    BioBox b = boxListModel.get(i);
                    if (b.isSubBox && b.subBoxName != null) usedSubNames.add(b.subBoxName.toLowerCase(Locale.ROOT));
                }
            }
            List<BioBox> parsed = parseHtmlIntoElements(html, usedSubNames);
            if (parsed.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "No importable content was found in the pasted HTML.");
                return;
            }
            final int[] counts = new int[4];
            recordDiscreteHistoryChange(() -> {
                if (replaceCheck.isSelected()) boxListModel.clear();
                int firstAddedIdx = boxListModel.size();
                for (BioBox item : parsed) {
                    boxListModel.addElement(item);
                    if (item.isSubBox) counts[1]++;
                    else if (item.style == BoxStyle.RICH_TEXT) counts[2]++;
                    else if (item.style == BoxStyle.IMAGE) counts[3]++;
                    else counts[0]++;
                }
                boxList.setSelectedIndex(firstAddedIdx);
                refreshOutputs();
            });
            dialog.dispose();
            JOptionPane.showMessageDialog(this,
                    "Imported " + parsed.size() + " element(s): "
                            + counts[0] + " box(es), "
                            + counts[1] + " sub-box(es), "
                            + counts[3] + " image(s), "
                            + counts[2] + " rich text block(s).");
        });

        btns.add(cancelBtn);
        btns.add(confirmBtn);
        bottom.add(btns, BorderLayout.EAST);

        content.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        applyThemeRecursive(dialog.getContentPane());
        dialog.setVisible(true);
    }

    private List<BioBox> parseHtmlIntoElements(String rawHtml, Set<String> usedSubNames) {
        List<BioBox> results = new ArrayList<>();
        String cleaned = rawHtml.replaceAll("(?s)<!--.*?-->", "").trim();
        if (cleaned.isEmpty()) return results;
        cleaned = unwrapOuterContainerDiv(cleaned);
        parseTopLevelChunks(cleaned, results, usedSubNames);
        return results;
    }

    private String unwrapOuterContainerDiv(String html) {
        String current = html.trim();
        while (true) {
            Matcher open = Pattern.compile("(?is)^<div\\b([^>]*)>").matcher(current);
            if (!open.find()) break;
            int endIdx = findMatchingDivEnd(current, 0);
            if (endIdx != current.length()) break;
            if (isStyledBox(extractAttr(open.group(1), "style"))) break;
            int innerStart = open.end();
            int innerEnd = current.toLowerCase(Locale.ROOT).lastIndexOf("</div>");
            if (innerEnd <= innerStart) break;
            current = current.substring(innerStart, innerEnd).trim();
        }
        return current;
    }

    private void parseTopLevelChunks(String html, List<BioBox> out, Set<String> usedSubNames) {
        int pos = 0;
        int len = html.length();
        // Matches either an <a ...><div> clickable card wrapper or a standard <div>
        Pattern blockPattern = Pattern.compile("(?is)(<a\\b([^>]*)>\\s*)?(<div\\b([^>]*)>)");

        while (pos < len) {
            Matcher m = blockPattern.matcher(html);
            if (!m.find(pos)) {
                addUnframedChunksWithImages(html.substring(pos), out);
                break;
            }

            String aAttrs = m.group(2);
            int divStart = m.start(3);
            int divEnd = findMatchingDivEnd(html, divStart);
            String style = extractAttr(m.group(4), "style");

            String wrappedHref = null;
            int blockStart = divStart;
            int blockEnd = divEnd;
            if (aAttrs != null) {
                Matcher closeA = Pattern.compile("(?is)^\\s*</a>").matcher(html.substring(divEnd));
                if (closeA.find()) {
                    wrappedHref = extractAttr(aAttrs, "href");
                    blockStart = m.start(1);
                    blockEnd = divEnd + closeA.end();
                }
            }

            if (blockStart > pos) {
                addUnframedChunksWithImages(html.substring(pos, blockStart), out);
            }

            int closeTagStart = html.toLowerCase(Locale.ROOT).lastIndexOf("</div>", divEnd);
            String inner = (closeTagStart >= m.end(3))
                    ? html.substring(m.end(3), closeTagStart).trim()
                    : html.substring(m.end(3), divEnd).trim();

            if (isStyledBox(style)) {
                List<BioBox> discoveredSubs = new ArrayList<>();
                BioBox mainBox = parseStyledDivBox(style, inner, discoveredSubs, usedSubNames);
                if (wrappedHref != null) {
                    mainBox.style = BoxStyle.EXTERNAL_LINK;
                    mainBox.externalLinkUrl = unescapeHtml(wrappedHref).trim();
                }
                out.add(mainBox);
                out.addAll(discoveredSubs);
            } else if (isStandaloneImageWrapper(inner)) {
                out.add(parseImageElementFromHtml(inner, style));
            } else if (containsStyledDiv(inner) || containsImgTag(inner)) {
                parseTopLevelChunks(inner, out, usedSubNames);
            } else {
                addUnframedChunksWithImages(html.substring(blockStart, blockEnd), out);
            }
            pos = blockEnd;
        }
    }

    private boolean isStandaloneImageWrapper(String innerHtml) {
        if (!containsImgTag(innerHtml)) return false;
        String withoutImg = innerHtml.replaceAll("(?is)<img\\b[^>]*>", "");
        return stripTags(withoutImg).replace("&nbsp;", " ").trim().isEmpty();
    }

    private boolean containsImgTag(String html) {
        return html != null && Pattern.compile("(?is)<img\\b[^>]*>").matcher(html).find();
    }

    private BioBox parseImageElementFromHtml(String htmlWithImg, String wrapperStyle) {
        Matcher m = Pattern.compile("(?is)<img\\b([^>]*)>").matcher(htmlWithImg);
        String src = "";
        String alt = "Image";
        boolean rounded = true;
        if (m.find()) {
            String attrs = m.group(1);
            String foundSrc = extractAttr(attrs, "src");
            if (foundSrc != null) src = foundSrc.trim();
            String foundAlt = extractAttr(attrs, "alt");
            if (foundAlt != null && !foundAlt.isBlank()) alt = unescapeHtml(foundAlt.trim());
            String imgStyle = extractAttr(attrs, "style");
            if (imgStyle != null && imgStyle.toLowerCase(Locale.ROOT).contains("border-radius: 0")) rounded = false;
        }
        boolean centered = wrapperStyle == null
                || wrapperStyle.toLowerCase(Locale.ROOT).contains("center")
                || htmlWithImg.toLowerCase(Locale.ROOT).contains("margin: 0 auto");
        Color frame = new Color(0x3898ff);
        BioBox imgBox = new BioBox(alt, "", "", BoxStyle.IMAGE, frame, frame, Color.WHITE, new Color(0x181a20), true, centered);
        imgBox.imageUrl = src;
        imgBox.imageAlt = alt;
        imgBox.imageRounded = rounded;
        return imgBox;
    }

    private void addUnframedChunksWithImages(String fragment, List<BioBox> out) {
        String trimmed = fragment.trim();
        if (trimmed.isEmpty()) return;
        Pattern imgPat = Pattern.compile("(?is)<img\\b[^>]*>");
        Matcher m = imgPat.matcher(trimmed);
        int last = 0;
        boolean foundAny = false;
        while (m.find()) {
            foundAny = true;
            if (m.start() > last) addRichTextChunks(trimmed.substring(last, m.start()), out);
            out.add(parseImageElementFromHtml(m.group(), null));
            last = m.end();
        }
        if (!foundAny) addRichTextChunks(trimmed, out);
        else if (last < trimmed.length()) addRichTextChunks(trimmed.substring(last), out);
    }

    private boolean isStyledBox(String style) {
        if (style == null || style.isBlank()) return false;
        String lower = style.toLowerCase(Locale.ROOT);
        boolean hasBorder = lower.contains("border:") || lower.contains("border-left:")
                || lower.contains("border-top:") || lower.contains("border-bottom:")
                || lower.contains("border-right:") || lower.contains("border-color:");
        boolean hasVisibleBg = (lower.contains("background:") || lower.contains("background-color:"))
                && !lower.matches("(?s).*background(?:-color)?\\s*:\\s*transparent.*");
        return hasBorder || hasVisibleBg;
    }

    private boolean containsStyledDiv(String html) {
        Matcher m = Pattern.compile("(?is)<div\\b([^>]*)>").matcher(html);
        while (m.find()) if (isStyledBox(extractAttr(m.group(1), "style"))) return true;
        return false;
    }

    private int findMatchingDivEnd(String html, int startIdx) {
        Pattern tagPattern = Pattern.compile("(?is)<(/?)div\\b[^>]*>");
        Matcher m = tagPattern.matcher(html);
        int depth = 0;
        if (!m.find(startIdx)) return html.length();
        do {
            if ("/".equals(m.group(1))) depth--;
            else depth++;
            if (depth == 0) return m.end();
        } while (m.find());
        return html.length();
    }

    private void addRichTextChunks(String fragment, List<BioBox> out) {
        String trimmed = fragment.trim();
        if (trimmed.isEmpty()) return;
        String visibleText = stripTags(trimmed).replace("&nbsp;", " ").trim();
        if (visibleText.isEmpty() && !trimmed.toLowerCase(Locale.ROOT).contains("<hr")) return;

        Matcher h1Finder = Pattern.compile("(?is)<h1\\b[^>]*>").matcher(trimmed);
        List<Integer> h1Starts = new ArrayList<>();
        while (h1Finder.find()) h1Starts.add(h1Finder.start());

        if (h1Starts.size() > 1) {
            int last = 0;
            for (int start : h1Starts) {
                if (start > last) createSingleRichText(trimmed.substring(last, start), out);
                last = start;
            }
            if (last < trimmed.length()) createSingleRichText(trimmed.substring(last), out);
        } else {
            createSingleRichText(trimmed, out);
        }
    }

    private void createSingleRichText(String htmlChunk, List<BioBox> out) {
        String cleaned = stripLeadingIndent(htmlChunk).trim();
        if (cleaned.isEmpty()) return;
        String visible = stripTags(cleaned).replace("&nbsp;", " ").trim();
        if (visible.isEmpty() && !cleaned.toLowerCase(Locale.ROOT).contains("<hr")) return;
        Color frame = new Color(0x3898ff);
        out.add(new BioBox(deriveLabelFromHtml(cleaned), "", cleaned, BoxStyle.RICH_TEXT, frame, frame, Color.WHITE, new Color(0x181a20), true, false));
    }

    private String deriveLabelFromHtml(String html) {
        Matcher heading = Pattern.compile("(?is)<h[1-6]\\b[^>]*>(.*?)</h[1-6]>").matcher(html);
        String raw = heading.find() ? stripTags(heading.group(1)) : stripTags(html);
        raw = unescapeHtml(raw).replaceAll("\\s+", " ").trim();
        if (raw.isEmpty()) return "Rich Text";
        return raw.length() > 32 ? raw.substring(0, 32) + "…" : raw;
    }

    private BioBox parseStyledDivBox(String style, String innerHtml, List<BioBox> outSubBoxes, Set<String> usedSubNames) {
        String lowerStyle = style.toLowerCase(Locale.ROOT);

        String bgProp = extractCssProperty(style, "background");
        if (bgProp == null) bgProp = extractCssProperty(style, "background-color");
        boolean transparent = (bgProp == null || bgProp.toLowerCase(Locale.ROOT).contains("transparent"));
        Color bgColor = transparent ? new Color(0x181a20) : parseFirstColor(bgProp, new Color(0x181a20));
        int bgOpacity = transparent ? 65 : parseAlphaPercent(bgProp, 65);

        String borderProp = extractCssProperty(style, "border");
        String borderLeftProp = extractCssProperty(style, "border-left");
        String borderColorProp = extractCssProperty(style, "border-color");
        Color frameColor = new Color(0x3898ff);
        if (borderLeftProp != null) frameColor = parseFirstColor(borderLeftProp, frameColor);
        else if (borderProp != null) frameColor = parseFirstColor(borderProp, frameColor);
        else if (borderColorProp != null) frameColor = parseFirstColor(borderColorProp, frameColor);

        String textColorProp = extractCssProperty(style, "color");
        Color contentColor = (textColorProp != null) ? parseFirstColor(textColorProp, Color.WHITE) : Color.WHITE;
        Color titleColor = frameColor;
        boolean centerText = lowerStyle.contains("text-align: center") || lowerStyle.contains("text-align:center");

        if (looksLikeStatsBox(innerHtml)) {
            BioBox stats = new BioBox("", "", "", BoxStyle.CHARACTER_STATS, frameColor, titleColor, contentColor, bgColor, transparent, centerText);
            stats.bgOpacity = bgOpacity;
            populateStatsFromHtml(stats, innerHtml);
            return stats;
        }

        BoxStyle detectedStyle;
        if (borderProp != null && borderProp.toLowerCase(Locale.ROOT).contains("dashed")) {
            detectedStyle = BoxStyle.DASHED_SECRET;
        } else if (borderProp != null && borderLeftProp != null) {
            detectedStyle = BoxStyle.WARNING_BOX;
        } else if (borderLeftProp != null) {
            detectedStyle = BoxStyle.ACCENT_ITEM;
        } else if (Pattern.compile("(?is)<h1\\b").matcher(innerHtml).find()
                || lowerStyle.contains("linear-gradient")
                || lowerStyle.contains("border-radius: 12px")) {
            detectedStyle = BoxStyle.HEADER_BANNER;
        } else {
            detectedStyle = BoxStyle.STANDARD_CARD;
        }

        String remaining = innerHtml.trim();
        String title = "";
        String subtitle = "";

        Matcher headingMatch = Pattern.compile("(?is)^<(h[1-3])\\b([^>]*)>(.*?)</\\1>\\s*").matcher(remaining);
        if (headingMatch.find()) {
            String hStyle = extractAttr(headingMatch.group(2), "style");
            if (hStyle != null) {
                String hc = extractCssProperty(hStyle, "color");
                if (hc != null) titleColor = parseFirstColor(hc, titleColor);
                if (!centerText && hStyle.toLowerCase(Locale.ROOT).contains("center")) centerText = true;
            }
            title = unescapeHtml(stripTags(headingMatch.group(3))).trim();
            remaining = remaining.substring(headingMatch.end()).trim();
        } else {
            Matcher strongMatch = Pattern.compile("(?is)^<strong\\b([^>]*)>(.*?)</strong>\\s*(?:<br\\s*/?>)?\\s*").matcher(remaining);
            if (strongMatch.find()) {
                String sStyle = extractAttr(strongMatch.group(1), "style");
                if (sStyle != null) {
                    String sc = extractCssProperty(sStyle, "color");
                    if (sc != null) titleColor = parseFirstColor(sc, titleColor);
                }
                title = unescapeHtml(stripTags(strongMatch.group(2))).trim();
                remaining = remaining.substring(strongMatch.end()).trim();
            }
        }

        Matcher subMatch = Pattern.compile("(?is)^<p\\b([^>]*)>(.*?)</p>\\s*").matcher(remaining);
        if (subMatch.find()) {
            String pStyle = extractAttr(subMatch.group(1), "style");
            String afterSub = remaining.substring(subMatch.end()).trim();
            boolean looksLikeSub = pStyle != null && (pStyle.contains("0.85em") || pStyle.contains("0.8em")
                    || pStyle.contains("0.9em") || pStyle.contains("opacity"));
            if (looksLikeSub && (!afterSub.isEmpty() || detectedStyle == BoxStyle.HEADER_BANNER)) {
                subtitle = unescapeHtml(stripTags(subMatch.group(2))).trim();
                remaining = afterSub;
            }
        }

        remaining = extractNestedSubBoxesAndImages(remaining, outSubBoxes, usedSubNames);

        String body = stripLeadingIndent(remaining).trim();
        Matcher singleP = Pattern.compile("(?is)^<p\\b[^>]*>(.*)</p>$").matcher(body);
        if (singleP.matches() && !containsBlockTags(singleP.group(1))) {
            body = singleP.group(1).replaceAll("(?i)<br\\s*/?>\\s*\\n?", "\n").trim();
        }

        BioBox box = new BioBox(title, subtitle, body, detectedStyle, frameColor, titleColor, contentColor, bgColor, transparent, centerText);
        box.bgOpacity = bgOpacity;
        return box;
    }

    private String extractNestedSubBoxesAndImages(String html, List<BioBox> outSubBoxes, Set<String> usedSubNames) {
        StringBuilder result = new StringBuilder();
        int pos = 0;
        int len = html.length();
        Pattern blockPattern = Pattern.compile("(?is)(<a\\b([^>]*)>\\s*)?(<div\\b([^>]*)>)");

        while (pos < len) {
            Matcher m = blockPattern.matcher(html);
            if (!m.find(pos)) {
                result.append(extractInlineImagesAsSubBoxes(html.substring(pos), outSubBoxes, usedSubNames));
                break;
            }

            String aAttrs = m.group(2);
            int divStart = m.start(3);
            int divEnd = findMatchingDivEnd(html, divStart);
            String style = extractAttr(m.group(4), "style");

            String wrappedHref = null;
            int blockStart = divStart;
            int blockEnd = divEnd;
            if (aAttrs != null) {
                Matcher closeA = Pattern.compile("(?is)^\\s*</a>").matcher(html.substring(divEnd));
                if (closeA.find()) {
                    wrappedHref = extractAttr(aAttrs, "href");
                    blockStart = m.start(1);
                    blockEnd = divEnd + closeA.end();
                }
            }

            if (blockStart > pos) {
                result.append(extractInlineImagesAsSubBoxes(html.substring(pos, blockStart), outSubBoxes, usedSubNames));
            }

            int closeTagStart = html.toLowerCase(Locale.ROOT).lastIndexOf("</div>", divEnd);
            String inner = (closeTagStart >= m.end(3))
                    ? html.substring(m.end(3), closeTagStart).trim()
                    : html.substring(m.end(3), divEnd).trim();

            if (isStyledBox(style)) {
                List<BioBox> nestedChildren = new ArrayList<>();
                BioBox childBox = parseStyledDivBox(style, inner, nestedChildren, usedSubNames);
                if (wrappedHref != null) {
                    childBox.style = BoxStyle.EXTERNAL_LINK;
                    childBox.externalLinkUrl = unescapeHtml(wrappedHref).trim();
                }
                childBox.isSubBox = true;
                String baseName = !childBox.title.isBlank() ? childBox.title
                        : (childBox.style == BoxStyle.CHARACTER_STATS ? childBox.getStatsDisplayName() : "SubBox");
                childBox.subBoxName = makeUniqueSubName(baseName, usedSubNames);
                outSubBoxes.add(childBox);
                outSubBoxes.addAll(nestedChildren);

                if (result.length() > 0 && result.charAt(result.length() - 1) != '\n') result.append("\n");
                result.append("((SUB-BOX:").append(childBox.subBoxName).append("))\n");
            } else if (isStandaloneImageWrapper(inner)) {
                BioBox imgSub = parseImageElementFromHtml(inner, style);
                imgSub.isSubBox = true;
                imgSub.subBoxName = makeUniqueSubName(imgSub.imageAlt.isBlank() ? "Image" : imgSub.imageAlt, usedSubNames);
                outSubBoxes.add(imgSub);

                if (result.length() > 0 && result.charAt(result.length() - 1) != '\n') result.append("\n");
                result.append("((SUB-BOX:").append(imgSub.subBoxName).append("))\n");
            } else {
                result.append(extractNestedSubBoxesAndImages(inner, outSubBoxes, usedSubNames));
            }
            pos = blockEnd;
        }
        return result.toString().trim();
    }

    private String extractInlineImagesAsSubBoxes(String fragment, List<BioBox> outSubBoxes, Set<String> usedSubNames) {
        if (!containsImgTag(fragment)) return fragment;
        Pattern imgPat = Pattern.compile("(?is)<img\\b[^>]*>");
        Matcher m = imgPat.matcher(fragment);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(fragment, last, m.start());
            BioBox imgSub = parseImageElementFromHtml(m.group(), null);
            imgSub.isSubBox = true;
            imgSub.subBoxName = makeUniqueSubName(imgSub.imageAlt.isBlank() ? "Image" : imgSub.imageAlt, usedSubNames);
            outSubBoxes.add(imgSub);
            sb.append("\n((SUB-BOX:").append(imgSub.subBoxName).append("))\n");
            last = m.end();
        }
        sb.append(fragment.substring(last));
        return sb.toString();
    }

    private String makeUniqueSubName(String rawBase, Set<String> usedSubNames) {
        String clean = rawBase == null ? "SubBox" : rawBase.replaceAll("[()]", "").trim();
        if (clean.isEmpty()) clean = "SubBox";
        if (clean.length() > 30) clean = clean.substring(0, 30).trim();
        String candidate = clean;
        int idx = 2;
        while (usedSubNames.contains(candidate.toLowerCase(Locale.ROOT))) {
            candidate = clean + " " + idx++;
        }
        usedSubNames.add(candidate.toLowerCase(Locale.ROOT));
        return candidate;
    }

    private String nextUniqueSubBoxName(String base) {
        Set<String> used = new HashSet<>();
        for (int i = 0; i < boxListModel.size(); i++) {
            BioBox b = boxListModel.get(i);
            if (b.isSubBox && b.subBoxName != null) used.add(b.subBoxName.toLowerCase(Locale.ROOT));
        }
        return makeUniqueSubName(base, used);
    }

    private boolean looksLikeStatsBox(String innerHtml) {
        String plain = stripTags(innerHtml.replaceAll("(?i)<br\\s*/?>", "\n"));
        if (!Pattern.compile("\\[-*\\|-*\\]").matcher(plain).find()) return false;
        int colonLines = 0;
        for (String line : plain.split("\\r?\\n")) {
            if (line.contains(":")) colonLines++;
        }
        return colonLines >= 2;
    }

    private void populateStatsFromHtml(BioBox stats, String innerHtml) {
        String bodyHtml = innerHtml.trim();

        Matcher quoteMatch = Pattern.compile("(?is)^<p\\b([^>]*font-style\\s*:\\s*italic[^>]*)>(.*?)</p>\\s*").matcher(bodyHtml);
        Matcher headingMatch = Pattern.compile("(?is)^<(h[1-3])\\b([^>]*)>(.*?)</\\1>\\s*").matcher(bodyHtml);

        if (quoteMatch.find()) {
            stats.statHeaderIsQuote = true;
            stats.statQuote = unescapeHtml(stripTags(quoteMatch.group(2))).trim();
            String qStyle = extractAttr(quoteMatch.group(1), "style");
            if (qStyle != null) {
                String qc = extractCssProperty(qStyle, "color");
                if (qc != null) stats.titleColor = parseFirstColor(qc, stats.titleColor);
            }
            bodyHtml = bodyHtml.substring(quoteMatch.end());
        } else if (headingMatch.find()) {
            stats.statHeaderIsQuote = false;
            stats.statQuote = unescapeHtml(stripTags(headingMatch.group(3))).trim();
            String hStyle = extractAttr(headingMatch.group(2), "style");
            if (hStyle != null) {
                String hc = extractCssProperty(hStyle, "color");
                if (hc != null) stats.titleColor = parseFirstColor(hc, stats.titleColor);
            }
            bodyHtml = bodyHtml.substring(headingMatch.end());
        } else {
            stats.statHeaderIsQuote = true;
            stats.statQuote = "";
        }

        String normalized = bodyHtml.replaceAll("(?i)<br\\s*/?>", "\n");
        String plain = unescapeHtml(stripTags(normalized)).replace('\u00A0', ' ');

        List<StatField> parsedStats = new ArrayList<>();
        Pattern barPat = Pattern.compile("\\[(-*\\|-*)\\]");
        for (String rawLine : plain.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;

            String label = line.substring(0, colon).trim();
            String rest = line.substring(colon + 1).trim();
            Matcher bm = barPat.matcher(rest);
            if (bm.find()) {
                String valPart = rest.substring(0, bm.start()).trim();
                StatUnit unit = StatUnit.NONE;
                double val = 0;
                double min = 0;
                double max = 100;
                int decimals = 0;
                String customSuffix = "";

                Matcher ftMatch = Pattern.compile("(-?\\d+)\\s*'\\s*(\\d+)").matcher(valPart);
                if (ftMatch.find()) {
                    unit = StatUnit.FEET_INCHES;
                    val = Integer.parseInt(ftMatch.group(1)) * 12 + Integer.parseInt(ftMatch.group(2));
                    min = Math.min(54, val);
                    max = Math.max(81, val);
                } else {
                    Matcher numMatch = Pattern.compile("(-?\\d+(?:\\.(\\d+))?)").matcher(valPart);
                    String trailing = "";
                    if (numMatch.find()) {
                        val = Double.parseDouble(numMatch.group(1));
                        if (numMatch.group(2) != null) {
                            decimals = Math.min(2, numMatch.group(2).length());
                        }
                        trailing = valPart.substring(numMatch.end()).trim();
                    }
                    String lowerTrail = trailing.toLowerCase(Locale.ROOT);
                    if ("cm".equals(lowerTrail)) {
                        unit = StatUnit.CM;
                        decimals = 0;
                        min = Math.min(137, Math.round(val));
                        max = Math.max(206, Math.round(val));
                    } else if ("kg".equals(lowerTrail)) {
                        unit = StatUnit.KG;
                        decimals = 0;
                        min = Math.min(30, Math.round(val));
                        max = Math.max(90, Math.round(val));
                    } else if ("lbs".equals(lowerTrail) || "lb".equals(lowerTrail)) {
                        unit = StatUnit.LBS;
                        decimals = 0;
                        min = Math.min(66, Math.round(val));
                        max = Math.max(198, Math.round(val));
                    } else {
                        unit = StatUnit.NONE;
                        customSuffix = trailing;
                        if (label.equalsIgnoreCase("Age") && trailing.isEmpty() && decimals == 0) {
                            min = Math.min(18, val);
                            max = Math.max(24, val);
                        } else {
                            min = Math.min(0, val);
                            max = Math.max(100, val);
                        }
                    }
                }
                StatField sf = new StatField(label, val, min, max, unit);
                sf.decimals = decimals;
                sf.customSuffix = customSuffix;
                parsedStats.add(sf);
            } else {
                parsedStats.add(new StatField(label, rest));
            }
        }

        if (!parsedStats.isEmpty()) {
            stats.stats = parsedStats;
        }
    }

    private String extractAttr(String tagAttrs, String attrName) {
        if (tagAttrs == null) return null;
        Matcher m = Pattern.compile("(?is)\\b" + Pattern.quote(attrName) + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").matcher(tagAttrs);
        if (m.find()) return m.group(2) != null ? m.group(2) : m.group(3);
        return null;
    }

    private String extractCssProperty(String style, String property) {
        if (style == null) return null;
        Matcher m = Pattern.compile("(?i)(?:^|;)\\s*" + Pattern.quote(property) + "\\s*:\\s*([^;]+)").matcher(style);
        return m.find() ? m.group(1).trim() : null;
    }

    private int parseAlphaPercent(String cssVal, int fallback) {
        if (cssVal == null) return fallback;
        Matcher m = Pattern.compile("rgba\\s*\\(\\s*\\d+\\s*,\\s*\\d+\\s*,\\s*\\d+\\s*,\\s*([0-9]*\\.?[0-9]+)\\s*\\)").matcher(cssVal);
        if (m.find()) {
            try {
                return Math.max(10, Math.min(100, (int) Math.round(Double.parseDouble(m.group(1)) * 100.0)));
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private Color parseFirstColor(String cssVal, Color fallback) {
        if (cssVal == null) return fallback;
        Matcher hex6 = Pattern.compile("#([0-9a-fA-F]{6})\\b").matcher(cssVal);
        if (hex6.find()) return new Color(Integer.parseInt(hex6.group(1), 16));

        Matcher hex3 = Pattern.compile("#([0-9a-fA-F]{3})\\b").matcher(cssVal);
        if (hex3.find()) {
            String s = hex3.group(1);
            return new Color(
                    Integer.parseInt("" + s.charAt(0) + s.charAt(0), 16),
                    Integer.parseInt("" + s.charAt(1) + s.charAt(1), 16),
                    Integer.parseInt("" + s.charAt(2) + s.charAt(2), 16)
            );
        }

        Matcher rgb = Pattern.compile("rgba?\\s*\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)").matcher(cssVal);
        if (rgb.find()) {
            return new Color(
                    Math.min(255, Integer.parseInt(rgb.group(1))),
                    Math.min(255, Integer.parseInt(rgb.group(2))),
                    Math.min(255, Integer.parseInt(rgb.group(3)))
            );
        }

        String lower = cssVal.toLowerCase(Locale.ROOT);
        if (lower.contains("white")) return Color.WHITE;
        if (lower.contains("black")) return Color.BLACK;
        if (lower.contains("red")) return new Color(0xff4444);
        if (lower.contains("blue")) return new Color(0x3b82f6);
        if (lower.contains("green")) return new Color(0x22c55e);
        if (lower.contains("yellow")) return new Color(0xeab308);
        if (lower.contains("orange")) return new Color(0xf97316);
        if (lower.contains("purple")) return new Color(0xa855f7);
        if (lower.contains("pink")) return new Color(0xec4899);
        if (lower.contains("cyan")) return new Color(0x06b6d4);
        if (lower.contains("gray") || lower.contains("grey")) return new Color(0x9ca3af);
        return fallback;
    }

    private String stripTags(String html) {
        return html == null ? "" : html.replaceAll("(?s)<[^>]+>", "");
    }

    private String unescapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ");
    }

    private String escapeAttr(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private boolean containsBlockTags(String html) {
        return html != null && Pattern.compile("(?i)<\\s*(div|p|h[1-6]|ul|ol|li|blockquote|hr|table)\\b").matcher(html).find();
    }

    private String stripLeadingIndent(String html) {
        if (html == null) return "";
        String[] lines = html.split("\\r?\\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            sb.append(lines[i].replaceFirst("^[ \\t]+", ""));
            if (i < lines.length - 1) sb.append("\n");
        }
        return sb.toString();
    }

    // ==================== STATE & UI SYNC ====================

    private void duplicateSelectedBox() {
        BioBox src = boxList.getSelectedValue();
        if (src == null) return;
        recordDiscreteHistoryChange(() -> {
            BioBox copy = src.deepCopy(false);
            if (copy.isSubBox) copy.subBoxName = nextUniqueSubBoxName(copy.subBoxName);
            int idx = boxList.getSelectedIndex();
            boxListModel.add(idx + 1, copy);
            boxList.setSelectedIndex(idx + 1);
            refreshOutputs();
        });
    }

    private void moveSelected(int delta) {
        int idx = boxList.getSelectedIndex();
        int target = idx + delta;
        if (idx >= 0 && target >= 0 && target < boxListModel.size()) {
            recordDiscreteHistoryChange(() -> {
                BioBox item = boxListModel.remove(idx);
                boxListModel.add(target, item);
                boxList.setSelectedIndex(target);
                refreshOutputs();
            });
        }
    }

    private String buildBarGraph(double value, double min, double max, int segments) {
        double span = Math.max(1e-9, max - min);
        double ratio = Math.max(0.0, Math.min(1.0, (value - min) / span));
        int markerIndex = (int) Math.round(ratio * (segments - 1));
        StringBuilder bar = new StringBuilder("[");
        for (int i = 0; i < segments; i++) bar.append(i == markerIndex ? "|" : "-");
        bar.append("]");
        return bar.toString();
    }

    private String repeatNbsp(int count) {
        return "&nbsp;".repeat(Math.max(1, count));
    }

    private void loadSelectedBox(boolean commitPendingFirst) {
        if (commitPendingFirst) commitPendingHistory();
        BioBox box = boxList.getSelectedValue();
        if (box == null) return;
        isUpdatingUI = true;
        isUpdatingStatUI = true;
        clearEditorHover();

        styleCombo.setSelectedItem(box.style);
        subBoxCheck.setSelected(box.isSubBox);
        subBoxRowLabel.setVisible(box.isSubBox);
        subBoxRowPanel.setVisible(box.isSubBox);
        subBoxNameField.setText(box.subBoxName == null ? "" : box.subBoxName);

        centerCheck.setSelected(box.centerText);
        noFillCheck.setSelected(box.transparentFill);
        opacitySlider.setValue(box.bgOpacity);
        opacityValueLabel.setText(box.bgOpacity + "%");

        boolean isRich = (box.style == BoxStyle.RICH_TEXT);
        boolean isImg = (box.style == BoxStyle.IMAGE);
        boolean isStats = (box.style == BoxStyle.CHARACTER_STATS);
        boolean isExtLink = (box.style == BoxStyle.EXTERNAL_LINK);
        boolean hasFrame = !isRich && !isImg;

        frameColorBtn.setEnabled(hasFrame);
        titleColorBtn.setEnabled(hasFrame);
        contentColorBtn.setEnabled(!isImg);
        noFillCheck.setEnabled(hasFrame);

        updateColorButton(frameColorBtn, box.frameColor);
        updateColorButton(titleColorBtn, box.titleColor);
        updateColorButton(contentColorBtn, box.contentColor);
        updateBgButtonState(box);

        if (isStats) {
            editorCardLayout.show(dynamicEditorPanel, "STATS");
            quoteField.setText(box.statQuote == null ? "" : box.statQuote);
            updateStatHeaderModeUI(box);
            statsListModel.clear();
            for (StatField sf : box.stats) statsListModel.addElement(sf);
            if (!statsListModel.isEmpty()) statsList.setSelectedIndex(0);
            rebuildQuickStatsPanel(box);
            isUpdatingStatUI = false;
            loadSelectedStat();
        } else if (isImg) {
            editorCardLayout.show(dynamicEditorPanel, "IMAGE");
            imageLabelField.setText(box.title == null ? "" : box.title);
            imageUrlField.setText(box.imageUrl == null ? "" : box.imageUrl);
            imageAltField.setText(box.imageAlt == null ? "" : box.imageAlt);
            imageRoundedCheck.setSelected(box.imageRounded);
            isUpdatingStatUI = false;
        } else {
            editorCardLayout.show(dynamicEditorPanel, "STANDARD");
            titleLabel.setText(isRich ? "List Label (Editor Only):" : "Title:");
            subtitleLabel.setVisible(!isRich);
            subtitleField.setVisible(!isRich);
            linkUrlLabel.setVisible(isExtLink);
            linkUrlField.setVisible(isExtLink);
            titleField.setText(box.title == null ? "" : box.title);
            subtitleField.setText(box.subtitle == null ? "" : box.subtitle);
            linkUrlField.setText(box.externalLinkUrl == null ? "" : box.externalLinkUrl);
            bodyPane.setText(box.body == null ? "" : box.body);
            isUpdatingStatUI = false;
            dynamicEditorPanel.revalidate();
            dynamicEditorPanel.repaint();
            SwingUtilities.invokeLater(this::highlightEditorSyntax);
        }

        isUpdatingUI = false;
        refreshPreviewOnly();
    }

    private void updateBgButtonState(BioBox box) {
        boolean hasFrame = (box.style != BoxStyle.RICH_TEXT && box.style != BoxStyle.IMAGE);
        boolean bgEnabled = hasFrame && !box.transparentFill;
        bgColorBtn.setEnabled(bgEnabled);
        opacitySlider.setEnabled(bgEnabled);
        opacityValueLabel.setEnabled(bgEnabled);

        if (!hasFrame) {
            bgColorBtn.setText("No Box Fill");
            bgColorBtn.setBackground(themeButtonBg);
            bgColorBtn.setForeground(themeMutedFg);
        } else if (box.transparentFill) {
            bgColorBtn.setText("Fill: None");
            bgColorBtn.setBackground(themeButtonBg);
            bgColorBtn.setForeground(themeMutedFg);
        } else {
            bgColorBtn.setText("Background");
            updateColorButton(bgColorBtn, box.bgColor);
        }
    }

    private void updateColorButton(JButton btn, Color c) {
        if (!btn.isEnabled()) {
            btn.setBackground(themeButtonBg);
            btn.setForeground(themeMutedFg);
            return;
        }
        btn.setBackground(c);
        double brightness = (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue());
        btn.setForeground(brightness > 140 ? Color.BLACK : Color.WHITE);
    }

    private void saveFormToBox(boolean discrete) {
        if (isUpdatingUI || isHighlighting) return;
        BioBox box = boxList.getSelectedValue();
        if (box == null) return;

        Runnable apply = () -> {
            BoxStyle previousStyle = box.style;
            boolean previousSub = box.isSubBox;

            box.style = (BoxStyle) styleCombo.getSelectedItem();
            box.isSubBox = subBoxCheck.isSelected();
            if (box.isSubBox && (box.subBoxName == null || box.subBoxName.isBlank()) && !previousSub) {
                box.subBoxName = nextUniqueSubBoxName("SubBox" + subBoxCounter++);
            } else if (box.isSubBox) {
                box.subBoxName = subBoxNameField.getText();
            }

            if (previousStyle != box.style && box.style == BoxStyle.CHARACTER_STATS) {
                box.centerText = false;
            } else {
                box.centerText = centerCheck.isSelected();
            }

            box.transparentFill = noFillCheck.isSelected();
            box.bgOpacity = opacitySlider.getValue();
            opacityValueLabel.setText(box.bgOpacity + "%");

            if (previousStyle != box.style || previousSub != box.isSubBox) {
                loadSelectedBox(false);
                boxList.repaint();
                refreshOutputs();
                return;
            }

            updateBgButtonState(box);

            if (box.style == BoxStyle.CHARACTER_STATS) {
                box.statQuote = quoteField.getText();
            } else if (box.style == BoxStyle.IMAGE) {
                box.title = imageLabelField.getText();
                box.imageUrl = imageUrlField.getText();
                box.imageAlt = imageAltField.getText();
                box.imageRounded = imageRoundedCheck.isSelected();
            } else {
                box.title = titleField.getText();
                box.subtitle = subtitleField.getText();
                if (box.style == BoxStyle.EXTERNAL_LINK) {
                    box.externalLinkUrl = linkUrlField.getText();
                }
                box.body = getBodyPaneText();
            }

            boxList.repaint();
            refreshOutputs();
        };

        if (discrete) {
            recordDiscreteHistoryChange(apply);
        } else {
            apply.run();
            scheduleContinuousHistoryCommit();
        }
    }

    private void attachListeners() {
        DocumentListener continuousDocListener = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { saveFormToBox(false); }
            public void removeUpdate(DocumentEvent e) { saveFormToBox(false); }
            public void changedUpdate(DocumentEvent e) { saveFormToBox(false); }
        };

        titleField.getDocument().addDocumentListener(continuousDocListener);
        subtitleField.getDocument().addDocumentListener(continuousDocListener);
        linkUrlField.getDocument().addDocumentListener(continuousDocListener);
        subBoxNameField.getDocument().addDocumentListener(continuousDocListener);
        imageLabelField.getDocument().addDocumentListener(continuousDocListener);
        imageUrlField.getDocument().addDocumentListener(continuousDocListener);
        imageAltField.getDocument().addDocumentListener(continuousDocListener);
        quoteField.getDocument().addDocumentListener(continuousDocListener);

        bodyPane.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                if (!isUpdatingUI && !isHighlighting) {
                    saveFormToBox(false);
                    SwingUtilities.invokeLater(JanitorBioBuilder.this::highlightEditorSyntax);
                }
            }
            public void removeUpdate(DocumentEvent e) {
                if (!isUpdatingUI && !isHighlighting) {
                    saveFormToBox(false);
                    SwingUtilities.invokeLater(JanitorBioBuilder.this::highlightEditorSyntax);
                }
            }
            public void changedUpdate(DocumentEvent e) {}
        });

        opacitySlider.addChangeListener(e -> saveFormToBox(false));

        styleCombo.addActionListener(e -> saveFormToBox(true));
        subBoxCheck.addActionListener(e -> saveFormToBox(true));
        centerCheck.addActionListener(e -> saveFormToBox(true));
        noFillCheck.addActionListener(e -> saveFormToBox(true));
        imageRoundedCheck.addActionListener(e -> saveFormToBox(true));

        // Preview Background Color Pickers
        previewBg1Btn.addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, "Choose Preview Background Base Color 1", previewBgColor1);
            if (chosen != null) {
                previewBgColor1 = chosen;
                updatePreviewBgSwatchButtons();
            }
        });
        previewBg2Btn.addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, "Choose Preview Background Base Color 2", previewBgColor2);
            if (chosen != null) {
                previewBgColor2 = chosen;
                updatePreviewBgSwatchButtons();
            }
        });
        previewGlow1Btn.addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, "Choose Preview Glow Shape Color 1", previewGlowColor1);
            if (chosen != null) {
                previewGlowColor1 = chosen;
                updatePreviewBgSwatchButtons();
            }
        });
        previewGlow2Btn.addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, "Choose Preview Glow Shape Color 2", previewGlowColor2);
            if (chosen != null) {
                previewGlowColor2 = chosen;
                updatePreviewBgSwatchButtons();
            }
        });
        previewBgResetBtn.addActionListener(e -> {
            previewBgColor1 = DEFAULT_PREVIEW_BG1;
            previewBgColor2 = DEFAULT_PREVIEW_BG2;
            previewGlowColor1 = DEFAULT_PREVIEW_GLOW1;
            previewGlowColor2 = DEFAULT_PREVIEW_GLOW2;
            updatePreviewBgSwatchButtons();
        });

        // Quote <-> Title mode toggle
        statHeaderSwitchBtn.addActionListener(e -> {
            BioBox box = boxList.getSelectedValue();
            if (box == null || box.style != BoxStyle.CHARACTER_STATS) return;
            recordDiscreteHistoryChange(() -> {
                box.statHeaderIsQuote = !box.statHeaderIsQuote;
                updateStatHeaderModeUI(box);
                refreshOutputs();
            });
        });

        // Customizable Stat Inspector Listeners
        statLabelField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateSelectedStatLabel(); }
            public void removeUpdate(DocumentEvent e) { updateSelectedStatLabel(); }
            public void changedUpdate(DocumentEvent e) { updateSelectedStatLabel(); }
        });

        statTextValueField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateSelectedStatTextValue(); }
            public void removeUpdate(DocumentEvent e) { updateSelectedStatTextValue(); }
            public void changedUpdate(DocumentEvent e) { updateSelectedStatTextValue(); }
        });

        statCustomSuffixField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateSelectedStatCustomSuffix(); }
            public void removeUpdate(DocumentEvent e) { updateSelectedStatCustomSuffix(); }
            public void changedUpdate(DocumentEvent e) { updateSelectedStatCustomSuffix(); }
        });

        statDecimalsCombo.addActionListener(e -> {
            if (isUpdatingUI || isUpdatingStatUI) return;
            StatField sf = statsList.getSelectedValue();
            BioBox box = boxList.getSelectedValue();
            Integer dec = (Integer) statDecimalsCombo.getSelectedItem();
            if (sf == null || dec == null || sf.unit != StatUnit.NONE || sf.decimals == dec) return;
            recordDiscreteHistoryChange(() -> {
                sf.decimals = dec;
                sf.minValue = sf.roundToPrecision(sf.minValue);
                sf.maxValue = sf.roundToPrecision(sf.maxValue);
                if (sf.maxValue <= sf.minValue) {
                    sf.maxValue = sf.roundToPrecision(sf.minValue + sf.getStepSize());
                }
                sf.numValue = sf.roundToPrecision(Math.max(sf.minValue, Math.min(sf.maxValue, sf.numValue)));
                isUpdatingStatUI = true;
                syncStatBarControls(sf);
                rebuildQuickStatsPanel(box);
                isUpdatingStatUI = false;
                statsList.repaint();
                boxList.repaint();
                refreshOutputs();
            });
        });

        statTypeCombo.addActionListener(e -> {
            if (isUpdatingUI || isUpdatingStatUI) return;
            StatField sf = statsList.getSelectedValue();
            BioBox box = boxList.getSelectedValue();
            StatType newType = (StatType) statTypeCombo.getSelectedItem();
            if (sf == null || newType == null || sf.type == newType) return;
            recordDiscreteHistoryChange(() -> {
                sf.type = newType;
                loadSelectedStat();
                rebuildQuickStatsPanel(box);
                statsList.repaint();
                boxList.repaint();
                refreshOutputs();
            });
        });

        statUnitCombo.addActionListener(e -> {
            if (isUpdatingUI || isUpdatingStatUI) return;
            StatField sf = statsList.getSelectedValue();
            BioBox box = boxList.getSelectedValue();
            StatUnit newUnit = (StatUnit) statUnitCombo.getSelectedItem();
            if (sf == null || newUnit == null || sf.unit == newUnit) return;
            recordDiscreteHistoryChange(() -> {
                sf.convertUnitTo(newUnit);
                loadSelectedStat();
                rebuildQuickStatsPanel(box);
                statsList.repaint();
                boxList.repaint();
                refreshOutputs();
            });
        });

        statMinSpinner.addChangeListener(e -> updateSelectedStatBarValues(false, true));
        statMaxSpinner.addChangeListener(e -> updateSelectedStatBarValues(false, true));
        statValueSpinner.addChangeListener(e -> updateSelectedStatBarValues(false, false));
        statValueSlider.addChangeListener(e -> updateSelectedStatBarValues(true, false));

        copySubBoxKeyBtn.addActionListener(e -> {
            BioBox box = boxList.getSelectedValue();
            if (box == null) return;
            String key = "((SUB-BOX:" + (box.subBoxName == null ? "" : box.subBoxName.trim()) + "))";
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(key), null);
            JOptionPane.showMessageDialog(this, "Copied " + key + "\nPaste it inside any main box's text field.");
        });

        frameColorBtn.addActionListener(e -> {
            BioBox box = boxList.getSelectedValue();
            if (box == null || !frameColorBtn.isEnabled()) return;
            Color chosen = JColorChooser.showDialog(this, "Choose Frame Color (Also Syncs Title)", box.frameColor);
            if (chosen != null) {
                recordDiscreteHistoryChange(() -> {
                    box.frameColor = chosen;
                    box.titleColor = chosen;
                    updateColorButton(frameColorBtn, chosen);
                    updateColorButton(titleColorBtn, chosen);
                    refreshOutputs();
                });
            }
        });

        titleColorBtn.addActionListener(e -> {
            BioBox box = boxList.getSelectedValue();
            if (box == null || !titleColorBtn.isEnabled()) return;
            Color chosen = JColorChooser.showDialog(this, "Choose Title / Quote Color", box.titleColor);
            if (chosen != null) {
                recordDiscreteHistoryChange(() -> {
                    box.titleColor = chosen;
                    updateColorButton(titleColorBtn, chosen);
                    refreshOutputs();
                });
            }
        });

        contentColorBtn.addActionListener(e -> {
            BioBox box = boxList.getSelectedValue();
            if (box == null || !contentColorBtn.isEnabled()) return;
            Color chosen = JColorChooser.showDialog(this, "Choose Content Text Color", box.contentColor);
            if (chosen != null) {
                recordDiscreteHistoryChange(() -> {
                    box.contentColor = chosen;
                    updateColorButton(contentColorBtn, chosen);
                    refreshOutputs();
                });
            }
        });

        bgColorBtn.addActionListener(e -> {
            BioBox box = boxList.getSelectedValue();
            if (box == null || !bgColorBtn.isEnabled()) return;
            Color chosen = JColorChooser.showDialog(this, "Choose Box Background Color", box.bgColor);
            if (chosen != null) {
                recordDiscreteHistoryChange(() -> {
                    box.bgColor = chosen;
                    updateColorButton(bgColorBtn, chosen);
                    refreshOutputs();
                });
            }
        });
    }

    // ==================== HTML GENERATION (EXPORT & SCROLL-PRESERVING PREVIEW) ====================

    private String toHex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    private String toRgbaCss(Color c, int opacityPercent) {
        double alpha = Math.max(0.0, Math.min(1.0, opacityPercent / 100.0));
        return String.format(Locale.ROOT, "rgba(%d, %d, %d, %.2f)", c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    private String buildPreviewTitleAttr(int boxId, int segId, Color bg, int opacityPercent, boolean transparentFill) {
        List<String> parts = new ArrayList<>();
        if (boxId >= 0) parts.add("id:" + boxId);
        if (segId >= 0) parts.add("seg:" + segId);
        if (!transparentFill && bg != null) {
            int alpha255 = (int) Math.round(Math.max(0, Math.min(100, opacityPercent)) * 2.55);
            parts.add("bg:" + bg.getRed() + "," + bg.getGreen() + "," + bg.getBlue() + "," + alpha255);
        }
        return parts.isEmpty() ? "" : " title=\"" + String.join("|", parts) + "\"";
    }

    private BioBox findSubBoxByName(String name) {
        if (name == null || name.isBlank()) return null;
        String target = name.trim();
        for (int i = 0; i < boxListModel.size(); i++) {
            BioBox b = boxListModel.get(i);
            if (b.isSubBox && b.subBoxName != null && b.subBoxName.trim().equalsIgnoreCase(target)) return b;
        }
        for (int i = 0; i < boxListModel.size(); i++) {
            BioBox b = boxListModel.get(i);
            if (b.isSubBox && b.title != null && b.title.trim().equalsIgnoreCase(target)) return b;
        }
        return null;
    }

    private void refreshOutputs() {
        final int savedHtmlY = (htmlOutputScroll != null)
                ? htmlOutputScroll.getVerticalScrollBar().getValue() : 0;

        String exportHtml = buildFullHtml(false);
        htmlOutput.setText(exportHtml);

        if (htmlOutputScroll != null) {
            SwingUtilities.invokeLater(() -> {
                JScrollBar bar = htmlOutputScroll.getVerticalScrollBar();
                int max = Math.max(0, bar.getMaximum() - bar.getVisibleAmount());
                bar.setValue(Math.min(savedHtmlY, max));
            });
        }
        refreshPreviewOnly();
    }

    private void refreshPreviewOnly() {
        final int savedPreviewY = (previewScroll != null)
                ? previewScroll.getVerticalScrollBar().getValue() : 0;

        currentEditorSpans.clear();
        nextPreviewSegId = 1;

        String previewInner = buildFullHtml(true);
        String fullDocHtml = "<html><body style=\"color: #ffffff; padding: 12px; margin: 0; font-family: sans-serif;\">"
                + previewInner + "</body></html>";

        try {
            HTMLEditorKit kit = (HTMLEditorKit) livePreview.getEditorKit();
            HTMLDocument doc = (HTMLDocument) kit.createDefaultDocument();
            doc.putProperty("IgnoreCharsetDirective", Boolean.TRUE);
            doc.setPreservesUnknownTags(false);
            try (StringReader reader = new StringReader(fullDocHtml)) {
                kit.read(reader, doc, 0);
            }
            livePreview.setDocument(doc);
        } catch (Exception ex) {
            try {
                HTMLEditorKit kit = (HTMLEditorKit) livePreview.getEditorKit();
                HTMLDocument fallbackDoc = (HTMLDocument) kit.createDefaultDocument();
                fallbackDoc.putProperty("IgnoreCharsetDirective", Boolean.TRUE);
                fallbackDoc.setPreservesUnknownTags(false);
                String safeFallback = "<html><body style=\"color: #ffffff; padding: 12px; margin: 0; font-family: sans-serif;\">"
                        + buildFullHtml(false) + "</body></html>";
                try (StringReader reader = new StringReader(safeFallback)) {
                    kit.read(reader, fallbackDoc, 0);
                }
                livePreview.setDocument(fallbackDoc);
            } catch (Exception ignored) {}
        }

        if (previewScroll != null) {
            SwingUtilities.invokeLater(() -> {
                JScrollBar bar = previewScroll.getVerticalScrollBar();
                int max = Math.max(0, bar.getMaximum() - bar.getVisibleAmount());
                bar.setValue(Math.min(savedPreviewY, max));
            });
        }
    }

    private String buildFullHtml(boolean forPreview) {
        StringBuilder sb = new StringBuilder();
        if (!forPreview) {
            sb.append("<div style=\"max-width: 680px; margin: 0 auto; font-family: sans-serif;\">\n");
        }

        BioBox selectedBox = boxList.getSelectedValue();
        Set<BioBox> visiting = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < boxListModel.size(); i++) {
            BioBox b = boxListModel.get(i);
            if (b.isSubBox) continue;
            renderElement(b, forPreview, selectedBox, visiting, sb);
        }

        if (!forPreview) sb.append("</div>");
        return sb.toString();
    }

    private void renderElement(BioBox b, boolean forPreview, BioBox selectedBox,
                               Set<BioBox> visiting, StringBuilder sb) {
        String frame = toHex(b.frameColor);
        String titleHex = toHex(b.titleColor);
        String contentHex = toHex(b.contentColor);
        String align = b.centerText ? "center" : "left";
        boolean trackEditorSpans = forPreview && (b == selectedBox);

        // 1. Separate IMAGE element
        if (b.style == BoxStyle.IMAGE) {
            String src = escapeAttr(b.imageUrl == null ? "" : b.imageUrl.trim());
            String alt = escapeAttr(b.imageAlt == null ? "" : b.imageAlt.trim());
            if (forPreview) {
                sb.append("<div").append(buildPreviewTitleAttr(b.id, -1, null, 0, true))
                  .append(" style=\"text-align: ").append(align).append("; margin: 0; padding: 2px;\">\n");
                sb.append("<img src=\"").append(src).append("\" alt=\"").append(alt).append("\">\n");
                sb.append("</div>\n");
                sb.append("<div style=\"height: 10px;\"></div>\n");
            } else {
                String marginCss = b.centerText ? "0 auto" : "0";
                String radiusCss = b.imageRounded ? " border-radius: 8px;" : "";
                sb.append("<div style=\"text-align: ").append(align).append("; margin: 12px 0;\">\n");
                sb.append("<img src=\"").append(src).append("\" alt=\"").append(alt)
                  .append("\" style=\"display: block; max-width: 100%; height: auto; margin: ").append(marginCss)
                  .append(";").append(radiusCss).append("\">\n");
                sb.append("</div>\n");
            }
            return;
        }

        // 2. Unframed RICH TEXT element
        if (b.style == BoxStyle.RICH_TEXT) {
            if (forPreview) {
                sb.append("<div").append(buildPreviewTitleAttr(b.id, -1, null, 0, true))
                  .append(" style=\"margin: 0; padding: 2px;\">\n");
            }
            if (b.body != null && !b.body.isBlank()) {
                renderBodyWithSubBoxes(b.body, contentHex, align, forPreview, trackEditorSpans, selectedBox, visiting, sb);
            }
            if (forPreview) {
                sb.append("</div>\n");
                sb.append("<div style=\"height: 8px;\"></div>\n");
            }
            return;
        }

        // 3. Framed box elements (including External Link clickable card)
        String bgCss = b.transparentFill ? "transparent" : toRgbaCss(b.bgColor, b.bgOpacity);
        String previewAttr = forPreview ? buildPreviewTitleAttr(b.id, -1, b.bgColor, b.bgOpacity, b.transparentFill) : "";
        String bgStylePart = forPreview ? "" : ("background: " + bgCss + "; ");
        boolean isCompactAccent = (b.style == BoxStyle.ACCENT_ITEM || b.style == BoxStyle.EXTERNAL_LINK);
        String marginPart = forPreview ? "margin: 0;" : (isCompactAccent ? "margin-bottom: 10px;" : "margin-bottom: 14px;");

        String boxStyleCss = switch (b.style) {
            case HEADER_BANNER -> bgStylePart + "border: 1px solid " + frame + "; color: " + contentHex + "; border-radius: 12px; padding: 16px; " + marginPart + " text-align: " + align + ";";
            case STANDARD_CARD, CHARACTER_STATS -> bgStylePart + "border: 1px solid " + frame + "; color: " + contentHex + "; border-radius: 10px; padding: 14px; " + marginPart + " text-align: " + align + ";";
            case WARNING_BOX -> bgStylePart + "border: 1px solid " + frame + "; border-left: 5px solid " + frame + "; color: " + contentHex + "; border-radius: 8px; padding: 14px; " + marginPart + " text-align: " + align + ";";
            case ACCENT_ITEM, EXTERNAL_LINK -> bgStylePart + "border-left: 4px solid " + frame + "; color: " + contentHex + "; border-radius: 6px; padding: 10px 14px; " + marginPart + " text-align: " + align + ";";
            case DASHED_SECRET -> bgStylePart + "border: 1px dashed " + frame + "; color: " + contentHex + "; border-radius: 10px; padding: 14px; " + marginPart + " text-align: " + align + ";";
            case RICH_TEXT, IMAGE -> "";
        };

        boolean wrapInExternalAnchor = (!forPreview && b.style == BoxStyle.EXTERNAL_LINK);
        if (wrapInExternalAnchor) {
            String href = (b.externalLinkUrl == null || b.externalLinkUrl.isBlank())
                    ? "#" : escapeAttr(b.externalLinkUrl.trim());
            sb.append("<a rel=\"noopener noreferrer\" href=\"").append(href)
              .append("\" target=\"_blank\" style=\"display: block; text-decoration: none; color: inherit;\">\n");
        }

        sb.append("<div").append(previewAttr).append(" style=\"").append(boxStyleCss).append("\">\n");

        if (b.style == BoxStyle.CHARACTER_STATS) {
            if (b.statQuote != null && !b.statQuote.isBlank()) {
                if (b.statHeaderIsQuote) {
                    sb.append("<p style=\"margin: 0 0 10px; color: ").append(titleHex)
                      .append("; text-align: ").append(align)
                      .append("; font-weight: bold; font-style: italic; font-size: 1.02em;\">")
                      .append(b.statQuote).append("</p>\n");
                } else {
                    sb.append("<h2 style=\"margin: 0 0 10px; color: ").append(titleHex)
                      .append("; text-align: ").append(align)
                      .append("; font-size: 1.15em;\">")
                      .append(b.statQuote).append("</h2>\n");
                }
            }

            int maxBarLabelLen = 0;
            for (StatField sf : b.stats) {
                if (sf.type == StatType.VALUE_BAR) {
                    String prefix = (sf.label == null ? "" : sf.label) + ": " + sf.formatNumber(sf.numValue);
                    if (prefix.length() > maxBarLabelLen) maxBarLabelLen = prefix.length();
                }
            }
            int targetCol = maxBarLabelLen + 2;

            sb.append("<p style=\"margin: 0; color: ").append(contentHex)
              .append("; text-align: ").append(align)
              .append("; line-height: 1.65; font-size: 0.93em;\">");
            for (int idx = 0; idx < b.stats.size(); idx++) {
                StatField sf = b.stats.get(idx);
                String safeLabel = sf.label == null ? "" : sf.label;
                if (sf.type == StatType.VALUE_BAR) {
                    String valStr = sf.formatNumber(sf.numValue);
                    int prefixLen = (safeLabel + ": " + valStr).length();
                    String pad = repeatNbsp(targetCol - prefixLen);
                    String bar = buildBarGraph(sf.numValue, sf.minValue, sf.maxValue, 13);
                    sb.append("<span style=\"font-family: monospace;\"><strong>")
                      .append(safeLabel).append(":</strong> ").append(valStr)
                      .append(pad).append(bar).append("</span>");
                } else {
                    sb.append("<strong>").append(safeLabel).append(":</strong> ")
                      .append(sf.textValue == null ? "" : sf.textValue);
                }
                if (idx < b.stats.size() - 1) sb.append("<br>\n");
            }
            sb.append("</p>\n");
        } else {
            if (b.title != null && !b.title.isBlank()) {
                String headingTag = (b.style == BoxStyle.HEADER_BANNER) ? "h1" : "h2";
                String fontSize = (b.style == BoxStyle.HEADER_BANNER) ? "1.5em" : "1.15em";
                sb.append("<").append(headingTag)
                  .append(" style=\"margin: 0 0 4px; color: ").append(titleHex).append("; font-size: ").append(fontSize).append(";\">")
                  .append(b.title).append("</").append(headingTag).append(">\n");
            }

            if (b.subtitle != null && !b.subtitle.isBlank()) {
                sb.append("<p style=\"margin: 0 0 8px; color: ").append(contentHex).append("; opacity: 0.8; font-size: 0.85em;\">")
                  .append(b.subtitle).append("</p>\n");
            }

            if (b.body != null && !b.body.isBlank()) {
                renderBodyWithSubBoxes(b.body, contentHex, align, forPreview, trackEditorSpans, selectedBox, visiting, sb);
            }
        }

        sb.append("</div>\n");
        if (wrapInExternalAnchor) {
            sb.append("</a>\n");
        }
        if (forPreview) sb.append("<div style=\"height: 12px;\"></div>\n");
    }

    private void renderBodyWithSubBoxes(String rawBody, String contentHex, String align,
                                        boolean forPreview, boolean trackEditorSpans,
                                        BioBox selectedBox, Set<BioBox> visiting, StringBuilder sb) {
        Pattern subPattern = Pattern.compile("\\(\\(SUB-BOX:([^)]+)\\)\\)");
        Matcher m = subPattern.matcher(rawBody);
        int last = 0;

        while (m.find()) {
            if (m.start() > last) {
                appendTextSegment(rawBody, last, m.start(), contentHex, align, forPreview, trackEditorSpans, sb);
            }

            String key = m.group(1).trim();
            int segId = trackEditorSpans ? nextPreviewSegId++ : -1;
            if (trackEditorSpans) currentEditorSpans.add(new BodyElementSpan(segId, m.start(), m.end(), key));

            BioBox sub = findSubBoxByName(key);
            if (sub == null) {
                appendMissingBoxWarning(key, segId, forPreview, sb);
            } else if (visiting.contains(sub)) {
                appendCircularBoxWarning(key, segId, forPreview, sb);
            } else {
                visiting.add(sub);
                if (forPreview) sb.append("<div style=\"height: 6px;\"></div>\n");
                renderElement(sub, forPreview, selectedBox, visiting, sb);
                visiting.remove(sub);
            }
            last = m.end();
        }

        if (last < rawBody.length()) {
            appendTextSegment(rawBody, last, rawBody.length(), contentHex, align, forPreview, trackEditorSpans, sb);
        }
    }

    private void appendMissingBoxWarning(String missingKey, int segId, boolean forPreview, StringBuilder sb) {
        if (forPreview) {
            sb.append("<div style=\"height: 6px;\"></div>\n");
            sb.append("<div").append(buildPreviewTitleAttr(-1, segId, new Color(220, 38, 38), 30, false))
              .append(" style=\"border: 1px solid #ff3b3b; border-left: 5px solid #ff3b3b; color: #ff8080; padding: 10px 12px; margin: 0; text-align: center;\">\n");
            sb.append("<strong>⚠️ BOX MISSING</strong><br><span style=\"font-size: 0.85em;\">Invalid sub-box key: &quot;")
              .append(escapeAttr(missingKey)).append("&quot;</span>\n");
            sb.append("</div>\n");
            sb.append("<div style=\"height: 8px;\"></div>\n");
        } else {
            sb.append("<div style=\"background: rgba(220, 38, 38, 0.25); border: 1px solid #ff3b3b; border-left: 5px solid #ff3b3b; color: #ff8080; border-radius: 6px; padding: 10px 12px; margin: 8px 0; text-align: center;\">\n");
            sb.append("<strong>⚠️ BOX MISSING</strong><br><span style=\"font-size: 0.85em;\">Invalid sub-box key: &quot;")
              .append(escapeAttr(missingKey)).append("&quot;</span>\n");
            sb.append("</div>\n");
        }
    }

    private void appendCircularBoxWarning(String key, int segId, boolean forPreview, StringBuilder sb) {
        String bgPart = forPreview ? "" : "background: rgba(255, 165, 0, 0.22); ";
        String attr = forPreview ? buildPreviewTitleAttr(-1, segId, new Color(255, 165, 0), 28, false) : "";
        sb.append("<div").append(attr).append(" style=\"").append(bgPart)
          .append("border: 1px solid #ffaa00; color: #ffd27d; border-radius: 6px; padding: 8px 12px; margin: 6px 0; text-align: center;\">\n");
        sb.append("<strong>⚠️ LOOP DETECTED:</strong> Sub-box &quot;").append(escapeAttr(key)).append("&quot; references itself.\n");
        sb.append("</div>\n");
    }

    private void appendTextSegment(String fullBody, int sliceStart, int sliceEnd,
                                   String contentHex, String align,
                                   boolean forPreview, boolean trackEditorSpans, StringBuilder sb) {
        String rawSlice = fullBody.substring(sliceStart, sliceEnd);
        if (rawSlice.trim().isEmpty()) return;

        if (forPreview && trackEditorSpans) {
            appendAnnotatedPreviewSegment(rawSlice, sliceStart, contentHex, align, sb);
            return;
        }

        String zeroIndented = stripLeadingIndent(rawSlice).trim();
        if (zeroIndented.isEmpty()) return;

        if (containsImgTag(zeroIndented)) {
            Pattern imgPat = Pattern.compile("(?is)<img\\b([^>]*)>");
            Matcher m = imgPat.matcher(zeroIndented);
            int last = 0;
            while (m.find()) {
                String before = zeroIndented.substring(last, m.start()).trim();
                if (!before.isEmpty()) appendPureTextOrBlock(before, contentHex, align, sb);

                String attrs = m.group(1);
                String src = escapeAttr(extractAttr(attrs, "src") != null ? extractAttr(attrs, "src") : "");
                String alt = escapeAttr(extractAttr(attrs, "alt") != null ? extractAttr(attrs, "alt") : "");
                if (forPreview) {
                    sb.append("<div style=\"text-align: ").append(align).append("; margin: 6px 0;\">\n");
                    sb.append("<img src=\"").append(src).append("\" alt=\"").append(alt).append("\">\n");
                    sb.append("</div>\n");
                } else {
                    String marginCss = "center".equals(align) ? "0 auto" : "0";
                    sb.append("<div style=\"text-align: ").append(align).append("; margin: 8px 0;\">\n");
                    sb.append("<img src=\"").append(src).append("\" alt=\"").append(alt)
                      .append("\" style=\"display: block; max-width: 100%; height: auto; margin: ").append(marginCss).append(";\">\n");
                    sb.append("</div>\n");
                }
                last = m.end();
            }
            String after = zeroIndented.substring(last).trim();
            if (!after.isEmpty()) appendPureTextOrBlock(after, contentHex, align, sb);
            return;
        }

        appendPureTextOrBlock(zeroIndented, contentHex, align, sb);
    }

    private static class OpenTagTracker {
        final String tagName;
        final int segId;
        final int openStart;
        final int openEnd;
        OpenTagTracker(String tagName, int segId, int openStart, int openEnd) {
            this.tagName = tagName;
            this.segId = segId;
            this.openStart = openStart;
            this.openEnd = openEnd;
        }
    }

    private void appendAnnotatedPreviewSegment(String rawSlice, int baseOffset,
                                               String contentHex, String align, StringBuilder sb) {
        if (!rawSlice.contains("<")) {
            int lineStart = 0;
            String[] lines = rawSlice.split("\n", -1);
            for (String line : lines) {
                int lineEnd = lineStart + line.length();
                if (!line.trim().isEmpty()) {
                    int segId = nextPreviewSegId++;
                    currentEditorSpans.add(new BodyElementSpan(segId, baseOffset + lineStart, baseOffset + lineEnd, null));
                    sb.append("<p title=\"seg:").append(segId).append("\" style=\"margin: 0 0 6px; color: ")
                      .append(contentHex).append("; text-align: ").append(align)
                      .append("; line-height: 1.5; font-size: 0.93em;\">")
                      .append(line.trim()).append("</p>\n");
                }
                lineStart = lineEnd + 1;
            }
            return;
        }

        StringBuilder annotated = new StringBuilder();
        Deque<OpenTagTracker> stack = new ArrayDeque<>();
        Pattern tagPat = Pattern.compile("(?s)<[^>]+>");
        Matcher m = tagPat.matcher(rawSlice);
        int cursor = 0;

        while (m.find()) {
            if (m.start() > cursor) annotated.append(rawSlice, cursor, m.start());
            String tok = m.group();
            int absStart = baseOffset + m.start();
            int absEnd = baseOffset + m.end();

            if (tok.startsWith("</")) {
                Matcher closeM = Pattern.compile("(?i)^</\\s*([a-z0-9]+)").matcher(tok);
                if (closeM.find()) closeTrackedTag(stack, closeM.group(1).toLowerCase(Locale.ROOT), absEnd);
                annotated.append(tok);
            } else if (tok.startsWith("<!")) {
                annotated.append(tok);
            } else {
                Matcher openM = Pattern.compile("(?is)^<\\s*([a-z0-9]+)([^>]*?)(/?)>$").matcher(tok);
                if (openM.find()) {
                    String tagName = openM.group(1).toLowerCase(Locale.ROOT);
                    String attrs = openM.group(2);
                    boolean selfClose = !openM.group(3).isEmpty() || VOID_HTML_TAGS.contains(tagName);

                    if ("img".equals(tagName)) {
                        int segId = nextPreviewSegId++;
                        currentEditorSpans.add(new BodyElementSpan(segId, absStart, absEnd, null));
                        String src = escapeAttr(extractAttr(attrs, "src") != null ? extractAttr(attrs, "src") : "");
                        String alt = escapeAttr(extractAttr(attrs, "alt") != null ? extractAttr(attrs, "alt") : "");
                        if (stack.isEmpty()) {
                            annotated.append("<div title=\"seg:").append(segId).append("\" style=\"text-align: ")
                                     .append(align).append("; margin: 6px 0;\"><img src=\"").append(src)
                                     .append("\" alt=\"").append(alt).append("\"></div>");
                        } else {
                            annotated.append("<br><img title=\"seg:").append(segId).append("\" src=\"").append(src)
                                     .append("\" alt=\"").append(alt).append("\"><br>");
                        }
                    } else if (selfClose) {
                        annotated.append(tok);
                    } else {
                        int segId = nextPreviewSegId++;
                        stack.push(new OpenTagTracker(tagName, segId, absStart, absEnd));
                        annotated.append(injectSegIntoOpenTag(tagName, attrs, segId));
                    }
                } else {
                    annotated.append(tok);
                }
            }
            cursor = m.end();
        }
        if (cursor < rawSlice.length()) annotated.append(rawSlice.substring(cursor));
        while (!stack.isEmpty()) {
            OpenTagTracker leftover = stack.pop();
            currentEditorSpans.add(new BodyElementSpan(leftover.segId, leftover.openStart, leftover.openEnd, null));
        }

        appendPureTextOrBlock(stripLeadingIndent(annotated.toString()).trim(), contentHex, align, sb);
    }

    private void closeTrackedTag(Deque<OpenTagTracker> stack, String closeTag, int closeAbsEnd) {
        boolean found = false;
        for (OpenTagTracker t : stack) {
            if (t.tagName.equals(closeTag)) { found = true; break; }
        }
        if (!found) return;
        while (!stack.isEmpty()) {
            OpenTagTracker popped = stack.pop();
            currentEditorSpans.add(new BodyElementSpan(popped.segId, popped.openStart, closeAbsEnd, null));
            if (popped.tagName.equals(closeTag)) break;
        }
    }

    private String injectSegIntoOpenTag(String tagName, String attrs, int segId) {
        String existingTitle = extractAttr(attrs, "title");
        if (existingTitle != null) {
            String replaced = attrs.replaceFirst("(?is)\\btitle\\s*=\\s*(\"[^\"]*\"|'[^']*')",
                    "title=\"" + escapeAttr(existingTitle + "|seg:" + segId) + "\"");
            return "<" + tagName + replaced + ">";
        }
        return "<" + tagName + attrs + " title=\"seg:" + segId + "\">";
    }

    private void appendPureTextOrBlock(String text, String contentHex, String align, StringBuilder sb) {
        if (containsBlockTags(text)) {
            sb.append(text).append("\n");
        } else {
            String formatted = text.replace("\n", "<br>");
            sb.append("<p style=\"margin: 0 0 6px; color: ").append(contentHex)
              .append("; text-align: ").append(align).append("; line-height: 1.5; font-size: 0.93em;\">")
              .append(formatted).append("</p>\n");
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {}
            new JanitorBioBuilder().setVisible(true);
        });
    }
}