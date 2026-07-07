package com.axiomodyssey.axiomlib.client.gui.world;

import java.awt.Desktop;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import net.minecraft.client.AnvilConverterException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiCreateWorld;
import net.minecraft.client.gui.GuiErrorScreen;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiYesNo;
import net.minecraft.client.gui.GuiYesNoCallback;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.storage.ISaveFormat;
import net.minecraft.world.storage.SaveFormatComparator;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.axiomodyssey.axiomlib.AxiomLib;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Современный экран выбора миров в стиле новых версий: строка поиска сверху,
 * прокручиваемый список с превью мира, названием, режимом и датой, кликабельный
 * путь к папке, кнопки действий по выбору. Заменяет ванильный {@code GuiSelectWorld}
 * через {@code GuiOpenEvent} (см. WorldSelectHandler) — без Mixin'ов.
 */
@SideOnly(Side.CLIENT)
public class GuiWorldSelectAxiom extends GuiScreen implements GuiYesNoCallback {

    private static final int LIST_TOP = 58;
    private static final ResourceLocation WORLD_ICON = new ResourceLocation("axiomlib", "textures/gui/world_icon.png");
    private static final long DOUBLE_CLICK_MS = 250L;

    private final GuiScreen parentScreen;
    private final DateFormat dateFormat = new SimpleDateFormat("dd.MM.yyyy  HH:mm");
    private final RenderItem itemRender = new RenderItem();

    private String title = "Select world";
    private final String[] gameModeNames = new String[3];
    private String conversionText = "";

    private final List<SaveFormatComparator> allWorlds = new ArrayList<SaveFormatComparator>();
    private final List<SaveFormatComparator> shown = new ArrayList<SaveFormatComparator>();
    private int selected = -1;
    private long lastClickTime;
    private boolean launching;
    private boolean pendingDelete;
    private String hoveredFolder; // папка под курсором (для клика по пути)
    private String hoveredModeTip; // подпись режима под курсором (для тултипа над иконкой)
    private List<String> hoveredPreviewTip; // тултип превью (сид + игровое время)
    private final java.util.Map<String, List<String>> infoCache = new java.util.HashMap<String, List<String>>();
    private final java.util.Map<String, String> seedCache = new java.util.HashMap<String, String>();
    private String toastText; // короткое уведомление (например, «Сид скопирован»)
    private long toastUntil;

    // сортировка: 0 — дата, 1 — имя, 2 — размер
    private int sortMode;
    // размеры миров на диске (байты), считаются в фоне; -1 пока не готово
    private final java.util.Map<String, Long> sizeCache = new java.util.concurrent.ConcurrentHashMap<String, Long>();
    private volatile boolean sizesDone;
    private boolean sizeSortApplied; // чтобы один раз пересортировать по размеру, когда размеры досчитались

    private GuiTextField searchField;
    private int searchX; // X строки поиска (для плейсхолдера)
    private WorldList list;
    private GuiButton playButton;
    private GuiButton editButton;
    private GuiButton deleteButton;
    private GuiButton duplicateButton;
    private GuiButton sortButton;
    private GuiButton exportButton;
    private volatile boolean pendingReload; // выставляется из фонового потока после импорта

    // контекстное меню по правому клику
    private boolean ctxOpen;
    private int ctxIndex, ctxX, ctxY, ctxW, ctxH;
    private String[] ctxItems;

    public GuiWorldSelectAxiom(GuiScreen parent) {
        this.parentScreen = parent;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true); // повтор клавиш при удержании (быстрое удаление и т.п.)
        WorldIconManager.INSTANCE.reset();
        this.title = I18n.format("selectWorld.title");
        this.conversionText = I18n.format("selectWorld.conversion");
        this.gameModeNames[WorldSettings.GameType.SURVIVAL.getID()] = I18n.format("gameMode.survival");
        this.gameModeNames[WorldSettings.GameType.CREATIVE.getID()] = I18n.format("gameMode.creative");
        this.gameModeNames[WorldSettings.GameType.ADVENTURE.getID()] = I18n.format("gameMode.adventure");

        try {
            loadWorlds();
        } catch (AnvilConverterException e) {
            this.mc.displayGuiScreen(new GuiErrorScreen("Unable to load worlds", e.getMessage()));
            return;
        }

        // строка поиска занимает середину: между левыми кнопками (Импорт/Экспорт) и правой (Сорт),
        // ширина строго до кнопки сортировки, без принудительного минимума (иначе наложение на узком окне)
        this.searchX = 160;
        int searchW = Math.max(30, (this.width - 172 - 6) - this.searchX);
        this.searchField = new GuiTextField(this.fontRendererObj, this.searchX, 34, searchW, 18);
        this.searchField.setMaxStringLength(64);
        this.searchField.setFocused(true);

        this.list = new WorldList();
        this.list.registerScrollButtons(4, 5);

        // два ряда по три кнопки: Играть/Создать/Копировать — Переименовать/Удалить/Отмена
        int col0 = this.width / 2 - 154;
        int col1 = this.width / 2 - 50;
        int col2 = this.width / 2 + 54;
        int rowTop = this.height - 52;
        int rowBottom = this.height - 28;
        this.buttonList.clear();
        this.buttonList
            .add(this.playButton = new GuiButton(1, col0, rowTop, 100, 20, I18n.format("axiomlib.selectWorld.play")));
        this.buttonList.add(new GuiButton(3, col1, rowTop, 100, 20, I18n.format("axiomlib.selectWorld.create")));
        this.buttonList.add(
            this.duplicateButton = new GuiButton(
                7,
                col2,
                rowTop,
                100,
                20,
                I18n.format("axiomlib.selectWorld.duplicate")));
        this.buttonList
            .add(this.editButton = new GuiButton(6, col0, rowBottom, 100, 20, I18n.format("selectWorld.rename")));
        this.buttonList
            .add(this.deleteButton = new GuiButton(2, col1, rowBottom, 100, 20, I18n.format("selectWorld.delete")));
        this.buttonList.add(new GuiButton(0, col2, rowBottom, 100, 20, I18n.format("gui.cancel")));

        // корзина + переключатель сортировки над списком, справа
        this.buttonList.add(new GuiButton(11, this.width - 172, 34, 68, 18, I18n.format("axiomlib.selectWorld.trash")));
        this.sortButton = new GuiButton(8, this.width - 96, 34, 90, 18, sortLabel());
        this.buttonList.add(this.sortButton);

        // импорт/экспорт .zip — слева сверху, с иконками (компактные)
        this.buttonList.add(
            new IconButton(9, 6, 34, 72, 18, I18n.format("axiomlib.selectWorld.import"), new ItemStack(Blocks.hopper)));
        this.exportButton = new IconButton(
            10,
            82,
            34,
            72,
            18,
            I18n.format("axiomlib.selectWorld.export"),
            new ItemStack(Items.paper));
        this.buttonList.add(this.exportButton);

        applyFilter();
    }

    private void loadWorlds() throws AnvilConverterException {
        ISaveFormat saveFormat = this.mc.getSaveLoader();
        List<SaveFormatComparator> saves = saveFormat.getSaveList();
        this.allWorlds.clear();
        this.allWorlds.addAll(saves);
        sortWorlds();
        computeSizesAsync();
    }

    private String sortLabel() {
        String mode = I18n.format(
            this.sortMode == 1 ? "axiomlib.selectWorld.sortName"
                : this.sortMode == 2 ? "axiomlib.selectWorld.sortSize" : "axiomlib.selectWorld.sortDate");
        return I18n.format("axiomlib.selectWorld.sort", mode);
    }

    private long worldSize(SaveFormatComparator w) {
        Long s = this.sizeCache.get(w.getFileName());
        return s == null ? -1L : s.longValue();
    }

    /** Сортирует allWorlds по текущему режиму: дата (по убыванию), имя (А-Я), размер (по убыванию). */
    private void sortWorlds() {
        if (this.sortMode == 1) {
            Collections.sort(this.allWorlds, new java.util.Comparator<SaveFormatComparator>() {

                @Override
                public int compare(SaveFormatComparator a, SaveFormatComparator b) {
                    return nameOf(a).compareToIgnoreCase(nameOf(b));
                }
            });
        } else if (this.sortMode == 2) {
            Collections.sort(this.allWorlds, new java.util.Comparator<SaveFormatComparator>() {

                @Override
                public int compare(SaveFormatComparator a, SaveFormatComparator b) {
                    return Long.compare(worldSize(b), worldSize(a));
                }
            });
        } else {
            Collections.sort(this.allWorlds); // натуральный порядок SaveFormatComparator = по дате
        }
    }

    private String nameOf(SaveFormatComparator w) {
        String s = w.getDisplayName();
        return s == null || s.isEmpty() ? w.getFileName() : s;
    }

    /** Фоновый подсчёт размеров папок миров; считает только недостающие, кэширует между перезагрузками. */
    private void computeSizesAsync() {
        final File saves = new File(this.mc.mcDataDir, "saves");
        final List<String> names = new ArrayList<String>();
        for (SaveFormatComparator w : this.allWorlds) {
            if (!this.sizeCache.containsKey(w.getFileName())) {
                names.add(w.getFileName());
            }
        }
        if (names.isEmpty()) {
            this.sizesDone = true;
            return;
        }
        this.sizesDone = false;
        new Thread(new Runnable() {

            @Override
            public void run() {
                for (String n : names) {
                    GuiWorldSelectAxiom.this.sizeCache.put(n, dirSize(new File(saves, n)));
                }
                GuiWorldSelectAxiom.this.sizesDone = true;
            }
        }, "AxiomWorldSize").start();
    }

    private static long dirSize(File dir) {
        long total = 0L;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                total += f.isDirectory() ? dirSize(f) : f.length();
            }
        }
        return total;
    }

    /** Сид и игровое время из level.dat (лениво, с кэшем). Пустой список, если прочитать не вышло. */
    private List<String> worldInfo(SaveFormatComparator w) {
        String folder = w.getFileName();
        List<String> cached = this.infoCache.get(folder);
        if (cached != null) {
            return cached;
        }
        List<String> info = new ArrayList<String>();
        try {
            File level = new File(new File(new File(this.mc.mcDataDir, "saves"), folder), "level.dat");
            if (level.exists()) {
                FileInputStream in = new FileInputStream(level);
                NBTTagCompound data;
                try {
                    data = CompressedStreamTools.readCompressed(in)
                        .getCompoundTag("Data");
                } finally {
                    in.close();
                }
                String seed = String.valueOf(data.getLong("RandomSeed"));
                this.seedCache.put(folder, seed);
                info.add(I18n.format("axiomlib.selectWorld.seed", seed));
                info.add(I18n.format("axiomlib.selectWorld.playtime", formatPlaytime(data.getLong("Time"))));
                info.add(
                    I18n.format(
                        "axiomlib.selectWorld.spawn",
                        data.getInteger("SpawnX") + " " + data.getInteger("SpawnY") + " " + data.getInteger("SpawnZ")));
                if (data.hasKey("Difficulty")) {
                    String[] diff = { "options.difficulty.peaceful", "options.difficulty.easy",
                        "options.difficulty.normal", "options.difficulty.hard" };
                    int d = Math.max(0, Math.min(3, data.getByte("Difficulty")));
                    info.add(I18n.format("axiomlib.selectWorld.difficulty", I18n.format(diff[d])));
                }
                String weather = data.getBoolean("thundering") ? "axiomlib.selectWorld.weatherStorm"
                    : data.getBoolean("raining") ? "axiomlib.selectWorld.weatherRain"
                        : "axiomlib.selectWorld.weatherClear";
                info.add(I18n.format("axiomlib.selectWorld.weather", I18n.format(weather)));
                info.add(EnumChatFormatting.DARK_GRAY + I18n.format("axiomlib.selectWorld.copyHint"));
            }
        } catch (Exception ignored) {
            // недоступно — оставим пусто
        }
        this.infoCache.put(folder, info);
        return info;
    }

    /** Копирует сид выбранного мира в буфер обмена и показывает тост. */
    private void copySeed(int index) {
        if (index < 0 || index >= this.shown.size()) {
            return;
        }
        SaveFormatComparator w = this.shown.get(index);
        worldInfo(w); // гарантируем, что seedCache заполнен
        String seed = this.seedCache.get(w.getFileName());
        if (seed != null) {
            setClipboardString(seed);
            this.toastText = I18n.format("axiomlib.selectWorld.seedCopied") + ": " + seed;
            this.toastUntil = System.currentTimeMillis() + 1800L;
        }
    }

    /** Тики мира → «Xч Yм» / «Yм». */
    private static String formatPlaytime(long ticks) {
        long minutes = ticks / 20L / 60L;
        long h = minutes / 60L;
        long m = minutes % 60L;
        return h > 0L ? h + "ч " + m + "м" : m + "м";
    }

    private static String formatSize(long bytes) {
        if (bytes < 0L) {
            return "";
        }
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format("%.0f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format("%.1f MB", mb);
        }
        return String.format("%.2f GB", mb / 1024.0);
    }

    private void applyFilter() {
        String q = this.searchField == null ? ""
            : this.searchField.getText()
                .trim()
                .toLowerCase();
        this.shown.clear();
        for (SaveFormatComparator w : this.allWorlds) {
            if (q.isEmpty() || displayName(w).toLowerCase()
                .contains(q)
                || w.getFileName()
                    .toLowerCase()
                    .contains(q)) {
                this.shown.add(w);
            }
        }
        if (this.selected >= this.shown.size()) {
            this.selected = -1;
        }
        updateButtons();
    }

    private void updateButtons() {
        boolean valid = this.selected >= 0 && this.selected < this.shown.size();
        if (this.playButton != null) {
            this.playButton.enabled = valid;
            this.editButton.enabled = valid;
            this.deleteButton.enabled = valid;
            this.duplicateButton.enabled = valid;
            if (this.exportButton != null) {
                this.exportButton.enabled = valid;
            }
        }
    }

    /** Рисует фрагмент строки заданным цветом и возвращает x-координату сразу после него. */
    private int drawSeg(net.minecraft.client.gui.FontRenderer fr, String s, int x, int y, int color) {
        drawString(fr, s, x, y, color);
        return x + fr.getStringWidth(s);
    }

    private String displayName(SaveFormatComparator w) {
        String s = w.getDisplayName();
        if (s == null || MathHelper.stringNullOrLengthZero(s)) {
            s = I18n.format("selectWorld.world") + " " + (this.allWorlds.indexOf(w) + 1);
        }
        return s;
    }

    private String gameMode(SaveFormatComparator w) {
        if (w.requiresConversion()) {
            return this.conversionText;
        }
        if (w.isHardcoreModeEnabled()) {
            return I18n.format("gameMode.hardcore");
        }
        String mode = this.gameModeNames[w.getEnumGameType()
            .getID()];
        if (w.getCheatsEnabled()) {
            mode = mode + ", " + I18n.format("selectWorld.cheats");
        }
        return mode;
    }

    private String lastPlayed(SaveFormatComparator w) {
        return this.dateFormat.format(new Date(w.getLastTimePlayed()));
    }

    /** Относительная дата последней игры: «сегодня» / «вчера» / «N дн. назад»; пусто для старых миров. */
    private String relativeDate(SaveFormatComparator w) {
        long t = w.getLastTimePlayed();
        if (t <= 0L) {
            return "";
        }
        java.util.Calendar now = java.util.Calendar.getInstance();
        java.util.Calendar then = java.util.Calendar.getInstance();
        then.setTimeInMillis(t);
        for (java.util.Calendar c : new java.util.Calendar[] { now, then }) {
            c.set(java.util.Calendar.HOUR_OF_DAY, 0);
            c.set(java.util.Calendar.MINUTE, 0);
            c.set(java.util.Calendar.SECOND, 0);
            c.set(java.util.Calendar.MILLISECOND, 0);
        }
        long days = (now.getTimeInMillis() - then.getTimeInMillis()) / 86400000L;
        if (days <= 0L) {
            return I18n.format("axiomlib.date.today");
        }
        if (days == 1L) {
            return I18n.format("axiomlib.date.yesterday");
        }
        if (days < 7L) {
            return I18n.format("axiomlib.date.daysAgo", days);
        }
        return "";
    }

    /**
     * Иконки предметов для режима мира (как в новых версиях): меч — выживание,
     * блок травы — креатив, карта — приключение, череп — хардкор. Если включены
     * читы, добавляется командный блок. Для миров, требующих конвертации, пусто.
     */
    private List<ItemStack> modeIcons(SaveFormatComparator w) {
        // только базовый режим; хардкор/читы показываются метками на превью, чтобы не дублировать
        List<ItemStack> icons = new ArrayList<ItemStack>();
        if (w.requiresConversion()) {
            return icons;
        }
        switch (w.getEnumGameType()
            .getID()) {
            case 1:
                icons.add(new ItemStack(Blocks.grass));
                break;
            case 2:
                icons.add(new ItemStack(Items.map));
                break;
            default:
                icons.add(new ItemStack(Items.iron_sword));
        }
        return icons;
    }

    /** Подписи для тултипов — в том же порядке, что и {@link #modeIcons}. */
    private List<String> modeLabels(SaveFormatComparator w) {
        List<String> labels = new ArrayList<String>();
        if (w.requiresConversion()) {
            return labels;
        }
        switch (w.getEnumGameType()
            .getID()) {
            case 1:
                labels.add(I18n.format("gameMode.creative"));
                break;
            case 2:
                labels.add(I18n.format("gameMode.adventure"));
                break;
            default:
                labels.add(I18n.format("gameMode.survival"));
        }
        return labels;
    }

    private void openWorldFolder(String folder) {
        final File dir = new File(new File(this.mc.mcDataDir, "saves"), folder);
        new Thread(new Runnable() {

            @Override
            public void run() {
                try {
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop()
                            .open(dir);
                    } else {
                        org.lwjgl.Sys.openURL(
                            dir.toURI()
                                .toString());
                    }
                } catch (Throwable t) {
                    AxiomLib.LOG.warn("Не удалось открыть папку мира", t);
                }
            }
        }, "AxiomOpenFolder").start();
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) {
            return;
        }
        switch (button.id) {
            case 0:
                this.mc.displayGuiScreen(this.parentScreen);
                break;
            case 1:
                playWorld(this.selected);
                break;
            case 2:
                requestDelete(this.selected);
                break;
            case 3:
                this.mc.displayGuiScreen(new GuiCreateWorld(this));
                break;
            case 6:
                requestRename(this.selected);
                break;
            case 7:
                duplicateWorld(this.selected);
                break;
            case 8:
                this.sortMode = (this.sortMode + 1) % 3;
                this.sizeSortApplied = this.sortMode != 2; // для размера пересортируем, когда размеры готовы
                this.sortButton.displayString = sortLabel();
                sortWorlds();
                applyFilter();
                break;
            case 9:
                importWorld();
                break;
            case 10:
                exportWorld(this.selected);
                break;
            case 11:
                this.mc.displayGuiScreen(new GuiTrashAxiom(this, new File(this.mc.mcDataDir, "saves")));
                break;
            default:
                break;
        }
    }

    /** Создаёт копию мира: имя папки — по названию мира + «(копия)», без нагромождения «-copy». */
    private void duplicateWorld(int index) {
        if (index < 0 || index >= this.shown.size()) {
            return;
        }
        SaveFormatComparator w = this.shown.get(index);
        String srcName = w.getFileName();
        File saves = new File(this.mc.mcDataDir, "saves");
        File src = new File(saves, srcName);
        if (!src.isDirectory()) {
            return;
        }
        // человекочитаемое имя копии на основе названия мира, а не имени папки
        String baseName = displayName(w) + " " + I18n.format("axiomlib.selectWorld.copySuffix");
        String folderBase = sanitizeFolder(baseName);
        File dst = new File(saves, folderBase);
        String levelName = baseName;
        int n = 2;
        while (dst.exists()) {
            dst = new File(saves, folderBase + " " + n);
            levelName = baseName + " " + n;
            n++;
        }
        try {
            copyDir(src, dst);
            // переименование уровня в level.dat (Data -> LevelName)
            File level = new File(dst, "level.dat");
            if (level.exists()) {
                NBTTagCompound root;
                FileInputStream in = new FileInputStream(level);
                try {
                    root = CompressedStreamTools.readCompressed(in);
                } finally {
                    in.close();
                }
                root.getCompoundTag("Data")
                    .setString("LevelName", levelName);
                FileOutputStream out = new FileOutputStream(level);
                try {
                    CompressedStreamTools.writeCompressed(root, out);
                } finally {
                    out.close();
                }
            }
            loadWorlds();
            applyFilter();
        } catch (Exception e) {
            AxiomLib.LOG.warn("Не удалось скопировать мир " + srcName, e);
        }
    }

    /** Убирает из имени папки символы, недопустимые в файловой системе. */
    private static String sanitizeFolder(String s) {
        String r = s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "")
            .trim();
        return r.isEmpty() ? "world" : r;
    }

    /** Импорт мира из .zip: диалог выбора файла в фоне, распаковка в saves, затем перезагрузка списка. */
    private void importWorld() {
        final File saves = new File(this.mc.mcDataDir, "saves");
        new Thread(new Runnable() {

            @Override
            public void run() {
                try {
                    File zip = chooseFile(I18n.format("axiomlib.selectWorld.importTitle"), null);
                    if (zip == null) {
                        return;
                    }
                    // имя папки по имени архива, уникальное
                    String base = sanitizeFolder(
                        zip.getName()
                            .replaceFirst("(?i)\\.zip$", ""));
                    File dst = new File(saves, base);
                    int n = 2;
                    while (dst.exists()) {
                        dst = new File(saves, base + " " + n);
                        n++;
                    }
                    unzipWorld(zip, dst);
                    GuiWorldSelectAxiom.this.pendingReload = true;
                } catch (Exception e) {
                    AxiomLib.LOG.warn("Не удалось импортировать мир из .zip", e);
                }
            }
        }, "AxiomWorldImport").start();
    }

    /** Экспорт выбранного мира в .zip: диалог сохранения в фоне, упаковка папки мира. */
    private void exportWorld(int index) {
        if (index < 0 || index >= this.shown.size()) {
            return;
        }
        final File src = new File(
            new File(this.mc.mcDataDir, "saves"),
            this.shown.get(index)
                .getFileName());
        final String suggested = sanitizeFolder(displayName(this.shown.get(index))) + ".zip";
        new Thread(new Runnable() {

            @Override
            public void run() {
                try {
                    File dst = chooseFile(I18n.format("axiomlib.selectWorld.exportTitle"), suggested);
                    if (dst == null) {
                        return;
                    }
                    if (!dst.getName()
                        .toLowerCase()
                        .endsWith(".zip")) {
                        dst = new File(dst.getParentFile(), dst.getName() + ".zip");
                    }
                    zipDir(src, dst);
                } catch (Exception e) {
                    AxiomLib.LOG.warn("Не удалось экспортировать мир в .zip", e);
                }
            }
        }, "AxiomWorldExport").start();
    }

    /** Модальный диалог выбора файла. suggested != null → режим сохранения. Возвращает null при отмене. */
    private static File chooseFile(String title, String suggested) {
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
        fc.setDialogTitle(title);
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("ZIP (*.zip)", "zip"));
        if (suggested != null) {
            fc.setSelectedFile(new File(suggested));
        }
        int res = suggested != null ? fc.showSaveDialog(null) : fc.showOpenDialog(null);
        return res == javax.swing.JFileChooser.APPROVE_OPTION ? fc.getSelectedFile() : null;
    }

    /**
     * Распаковка мира: если архив обёрнут одной корневой папкой — берём её содержимое,
     * иначе распаковываем как есть. Всё внутри dst (плоско, без вложенной папки-обёртки).
     */
    private static void unzipWorld(File zip, File dst) throws IOException {
        // определяем общий корневой префикс (папку-обёртку), если он один на весь архив
        String root = null;
        boolean single = true;
        java.util.zip.ZipInputStream probe = new java.util.zip.ZipInputStream(new FileInputStream(zip));
        try {
            java.util.zip.ZipEntry e;
            while ((e = probe.getNextEntry()) != null) {
                String name = e.getName()
                    .replace('\\', '/');
                int slash = name.indexOf('/');
                String top = slash < 0 ? name : name.substring(0, slash);
                if (root == null) {
                    root = top;
                } else if (!root.equals(top)) {
                    single = false;
                    break;
                }
            }
        } finally {
            probe.close();
        }
        final String strip = single && root != null ? root + "/" : "";

        dst.mkdirs();
        java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new FileInputStream(zip));
        try {
            byte[] buf = new byte[8192];
            java.util.zip.ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                String name = e.getName()
                    .replace('\\', '/');
                if (!strip.isEmpty() && name.startsWith(strip)) {
                    name = name.substring(strip.length());
                }
                if (name.isEmpty()) {
                    continue;
                }
                File out = new File(dst, name);
                // защита от zip-slip
                if (!out.getCanonicalPath()
                    .startsWith(dst.getCanonicalPath() + File.separator)) {
                    continue;
                }
                if (e.isDirectory()) {
                    out.mkdirs();
                } else {
                    out.getParentFile()
                        .mkdirs();
                    FileOutputStream fos = new FileOutputStream(out);
                    try {
                        int r;
                        while ((r = in.read(buf)) != -1) {
                            fos.write(buf, 0, r);
                        }
                    } finally {
                        fos.close();
                    }
                }
            }
        } finally {
            in.close();
        }
    }

    /** Упаковка папки мира в .zip (записи относительно самой папки мира). */
    private static void zipDir(File srcDir, File zipFile) throws IOException {
        java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new FileOutputStream(zipFile));
        try {
            zipInto(zos, srcDir, srcDir.getName() + "/", new byte[8192]);
        } finally {
            zos.close();
        }
    }

    private static void zipInto(java.util.zip.ZipOutputStream zos, File dir, String prefix, byte[] buf)
        throws IOException {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            String name = prefix + f.getName();
            if (f.isDirectory()) {
                zipInto(zos, f, name + "/", buf);
            } else {
                zos.putNextEntry(new java.util.zip.ZipEntry(name));
                FileInputStream fis = new FileInputStream(f);
                try {
                    int r;
                    while ((r = fis.read(buf)) != -1) {
                        zos.write(buf, 0, r);
                    }
                } finally {
                    fis.close();
                }
                zos.closeEntry();
            }
        }
    }

    private void copyDir(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            if (!dst.exists()) {
                dst.mkdirs();
            }
            String[] children = src.list();
            if (children != null) {
                for (String c : children) {
                    copyDir(new File(src, c), new File(dst, c));
                }
            }
        } else {
            java.nio.file.Files.copy(src.toPath(), dst.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Создаёт новый мир с настройками и сидом выбранного (экран создания предзаполняется). */
    private void recreateWorld(int index) {
        if (index < 0 || index >= this.shown.size()) {
            return;
        }
        String folder = this.shown.get(index)
            .getFileName();
        net.minecraft.world.storage.ISaveHandler handler = this.mc.getSaveLoader()
            .getSaveLoader(folder, false);
        net.minecraft.world.storage.WorldInfo info = handler.loadWorldInfo();
        handler.flush();
        if (info != null) {
            GuiCreateWorld gui = new GuiCreateWorld(this);
            gui.func_146318_a(info); // recreateFromExistingWorld — заполнить поля из level.dat
            this.mc.displayGuiScreen(gui);
        }
    }

    private void playWorld(int index) {
        if (index < 0 || index >= this.shown.size() || this.launching) {
            return;
        }
        this.launching = true;
        SaveFormatComparator w = this.shown.get(index);
        String folder = w.getFileName();
        String name = displayName(w);
        this.mc.displayGuiScreen(null);
        if (this.mc.getSaveLoader()
            .canLoadWorld(folder)) {
            this.mc.launchIntegratedServer(folder, name, null);
        }
    }

    @Override
    public void confirmClicked(boolean result, int id) {
        if (this.pendingDelete) {
            this.pendingDelete = false;
            if (result && id >= 0 && id < this.shown.size()) {
                ISaveFormat saveFormat = this.mc.getSaveLoader();
                saveFormat.flushCache();
                trashWorld(
                    this.shown.get(id)
                        .getFileName(),
                    saveFormat);
                try {
                    loadWorlds();
                } catch (AnvilConverterException ignored) {
                    // список останется прежним
                }
                this.selected = -1;
                applyFilter();
            }
            this.mc.displayGuiScreen(this);
        }
    }

    /**
     * «Удаление» = перенос папки мира в saves/.trash (можно восстановить вручную).
     * Если перенос не удался (например, разные тома) — откат к обычному удалению.
     */
    private void trashWorld(String folder, ISaveFormat saveFormat) {
        File saves = new File(this.mc.mcDataDir, "saves");
        File src = new File(saves, folder);
        File trash = new File(saves, ".trash");
        trash.mkdirs();
        File dst = new File(trash, folder);
        if (dst.exists()) {
            dst = new File(trash, folder + "-" + System.currentTimeMillis());
        }
        if (!src.renameTo(dst)) {
            saveFormat.deleteWorldDirectory(folder); // запасной путь — безвозвратно
        }
    }

    /** Диалог подтверждения удаления с именем и размером мира. */
    private void requestDelete(int index) {
        if (index < 0 || index >= this.shown.size()) {
            return;
        }
        SaveFormatComparator w = this.shown.get(index);
        String size = formatSize(worldSize(w));
        this.pendingDelete = true;
        String line = "'" + displayName(
            w) + "'" + (size.isEmpty() ? "" : "  ·  " + size) + "  " + I18n.format("selectWorld.deleteWarning");
        this.mc.displayGuiScreen(
            new GuiYesNo(
                this,
                I18n.format("selectWorld.deleteQuestion"),
                line,
                I18n.format("selectWorld.deleteButton"),
                I18n.format("gui.cancel"),
                index));
    }

    private void requestRename(int index) {
        if (index >= 0 && index < this.shown.size()) {
            this.mc.displayGuiScreen(
                new GuiRenameWorldAxiom(
                    this,
                    this.shown.get(index)
                        .getFileName()));
        }
    }

    /** Открывает контекстное меню для мира index в точке (mx, my), с привязкой к границам экрана. */
    private void openContext(int index, int mx, int my) {
        this.ctxIndex = index;
        this.ctxItems = new String[] { I18n.format("axiomlib.selectWorld.play"),
            I18n.format("axiomlib.selectWorld.duplicate"), I18n.format("axiomlib.selectWorld.recreate"),
            I18n.format("axiomlib.selectWorld.export"), I18n.format("axiomlib.selectWorld.openFolder"),
            I18n.format("selectWorld.rename"), I18n.format("selectWorld.delete") };
        int w = 0;
        for (String s : this.ctxItems) {
            w = Math.max(w, this.fontRendererObj.getStringWidth(s));
        }
        this.ctxW = w + 12;
        // высота с учётом отступа-разделителя перед последним пунктом («Удалить»)
        this.ctxH = this.ctxItems.length * 12 + 2 + CTX_GAP;
        this.ctxX = Math.min(mx, this.width - this.ctxW - 4);
        this.ctxY = Math.min(my, this.height - this.ctxH - 4);
        this.ctxOpen = true;
    }

    private static final int CTX_GAP = 5; // отступ перед деструктивным пунктом

    /** Верхняя Y-координата пункта i (с учётом отступа перед последним). */
    private int ctxItemTop(int i) {
        int sep = this.ctxItems.length - 1;
        return this.ctxY + 1 + i * 12 + (i >= sep ? CTX_GAP : 0);
    }

    private void handleContextClick(int mx, int my) {
        if (mx >= this.ctxX && mx < this.ctxX + this.ctxW) {
            for (int i = 0; i < this.ctxItems.length; i++) {
                int iy = ctxItemTop(i);
                if (my >= iy && my < iy + 12) {
                    dispatchContext(i);
                    break;
                }
            }
        }
        this.ctxOpen = false;
    }

    private void dispatchContext(int item) {
        int idx = this.ctxIndex;
        if (idx < 0 || idx >= this.shown.size()) {
            return;
        }
        switch (item) {
            case 0:
                playWorld(idx);
                break;
            case 1:
                duplicateWorld(idx);
                break;
            case 2:
                recreateWorld(idx);
                break;
            case 3:
                exportWorld(idx);
                break;
            case 4:
                openWorldFolder(
                    this.shown.get(idx)
                        .getFileName());
                break;
            case 5:
                requestRename(idx);
                break;
            case 6:
                requestDelete(idx);
                break;
            default:
                break;
        }
    }

    private void drawContextMenu(int mouseX, int mouseY) {
        if (!this.ctxOpen) {
            return;
        }
        int sep = this.ctxItems.length - 1;
        // мягкая тень
        drawRect(this.ctxX + 2, this.ctxY + 2, this.ctxX + this.ctxW + 3, this.ctxY + this.ctxH + 3, 0x90000000);
        // бирюзовая рамка + плотный непрозрачный фон
        drawRect(this.ctxX - 1, this.ctxY - 1, this.ctxX + this.ctxW + 1, this.ctxY + this.ctxH + 1, 0xFF43D6C4);
        drawRect(this.ctxX, this.ctxY, this.ctxX + this.ctxW, this.ctxY + this.ctxH, 0xFF181820);
        for (int i = 0; i < this.ctxItems.length; i++) {
            int iy = ctxItemTop(i);
            // разделитель перед деструктивным пунктом
            if (i == sep) {
                drawRect(this.ctxX + 3, iy - 3, this.ctxX + this.ctxW - 3, iy - 2, 0xFF3A3A46);
            }
            boolean hov = mouseX >= this.ctxX && mouseX < this.ctxX + this.ctxW && mouseY >= iy && mouseY < iy + 12;
            if (hov) {
                drawRect(this.ctxX, iy, this.ctxX + this.ctxW, iy + 12, 0x4043D6C4);
            }
            int color = i == sep ? 0xFF6B6B : hov ? 0xFFFFFF : 0xE0E0E0; // «Удалить» — красноватый
            this.drawString(this.fontRendererObj, this.ctxItems[i], this.ctxX + 6, iy + 2, color);
        }
    }

    /** Кнопка с иконкой предмета слева от текста. */
    @SideOnly(Side.CLIENT)
    class IconButton extends GuiButton {

        private final ItemStack icon;

        IconButton(int id, int x, int y, int w, int h, String text, ItemStack icon) {
            super(id, x, y, w, h, text);
            this.icon = icon;
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            super.drawButton(mc, mx, my);
            if (!this.visible) {
                return;
            }
            GL11.glPushAttrib(
                GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                    | GL11.GL_DEPTH_BUFFER_BIT
                    | GL11.GL_LIGHTING_BIT
                    | GL11.GL_CURRENT_BIT);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            RenderHelper.disableStandardItemLighting();
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GuiWorldSelectAxiom.this.itemRender.renderItemIntoGUI(
                GuiWorldSelectAxiom.this.fontRendererObj,
                mc.getTextureManager(),
                this.icon,
                this.xPosition + 4,
                this.yPosition + 1);
            GL11.glPopAttrib();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        // любой ввод закрывает контекстное меню
        if (this.ctxOpen) {
            this.ctxOpen = false;
            return;
        }
        // Enter — запустить выбранный мир, иначе первый в списке
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            if (!this.shown.isEmpty()) {
                playWorld(this.selected >= 0 ? this.selected : 0);
            }
            return;
        }
        // стрелки ↑/↓ — навигация по списку с автоскроллом
        if (keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN) {
            if (!this.shown.isEmpty()) {
                int n = this.shown.size();
                if (this.selected < 0) {
                    this.selected = keyCode == Keyboard.KEY_DOWN ? 0 : n - 1;
                } else if (keyCode == Keyboard.KEY_DOWN) {
                    this.selected = Math.min(n - 1, this.selected + 1);
                } else {
                    this.selected = Math.max(0, this.selected - 1);
                }
                updateButtons();
                this.list.scrollToVisible(this.selected);
            }
            return;
        }
        if (this.searchField != null && this.searchField.textboxKeyTyped(typedChar, keyCode)) {
            applyFilter();
        } else {
            super.keyTyped(typedChar, keyCode);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        // открытое контекстное меню перехватывает клик
        if (this.ctxOpen) {
            handleContextClick(mouseX, mouseY);
            return;
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (this.searchField != null) {
            this.searchField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (this.list == null) {
            return;
        }
        // правый клик по миру — контекстное меню
        if (mouseButton == 1) {
            int ri = this.list.func_148124_c(mouseX, mouseY);
            if (ri >= 0 && ri < this.shown.size()) {
                this.selected = ri;
                updateButtons();
                openContext(ri, mouseX, mouseY);
            }
            return;
        }
        if (mouseButton != 0) {
            return;
        }
        // клик по кликабельному пути к папке
        if (this.hoveredFolder != null) {
            openWorldFolder(this.hoveredFolder);
            return;
        }
        int idx = this.list.func_148124_c(mouseX, mouseY);
        if (idx >= 0 && idx < this.shown.size()) {
            // клик по превью — копируем сид в буфер обмена
            int slotX = this.width / 2 - this.list.getListWidth() / 2 + 2;
            if (mouseX >= slotX && mouseX < slotX + 32) {
                copySeed(idx);
            }
            boolean doubleClick = idx == this.selected
                && (System.currentTimeMillis() - this.lastClickTime) < DOUBLE_CLICK_MS;
            this.selected = idx;
            this.lastClickTime = System.currentTimeMillis();
            updateButtons();
            if (doubleClick) {
                playWorld(idx);
            }
        } else if (mouseY >= LIST_TOP && mouseY <= this.height - 60) {
            // клик по пустому месту списка — снять выделение
            this.selected = -1;
            updateButtons();
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int dw = Mouse.getEventDWheel();
        if (dw != 0 && this.list != null && !this.ctxOpen) {
            this.list.scrollBy(dw < 0 ? 18 : -18); // колесо вверх — вверх по списку
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (this.searchField != null) {
            this.searchField.updateCursorCounter();
        }
        // как только фоновый подсчёт размеров закончен — один раз пересортировать, если выбран режим «размер»
        if (this.sortMode == 2 && this.sizesDone && !this.sizeSortApplied) {
            this.sizeSortApplied = true;
            sortWorlds();
            applyFilter();
        }
        // после импорта из .zip перезагружаем список миров (в основном потоке)
        if (this.pendingReload) {
            this.pendingReload = false;
            try {
                loadWorlds();
                applyFilter();
            } catch (AnvilConverterException e) {
                AxiomLib.LOG.warn("Не удалось перезагрузить список миров после импорта", e);
            }
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.hoveredFolder = null; // будет выставлен в drawSlot, если курсор над путём
        this.hoveredModeTip = null; // будет выставлен в drawSlot, если курсор над иконкой режима
        this.hoveredPreviewTip = null; // будет выставлен в drawSlot, если курсор над превью
        this.list.drawScreen(mouseX, mouseY, partialTicks);
        String titleText = this.title;
        if (!this.allWorlds.isEmpty()) {
            titleText += " (" + this.shown.size() + ")";
            long total = 0L;
            boolean any = false;
            for (SaveFormatComparator w : this.allWorlds) {
                long s = worldSize(w);
                if (s > 0L) {
                    total += s;
                    any = true;
                }
            }
            if (any) {
                titleText += "  ·  " + formatSize(total);
            }
        }
        this.drawCenteredString(this.fontRendererObj, titleText, this.width / 2, 14, 0xFFFFFF);
        this.searchField.drawTextBox();
        if (this.searchField.getText()
            .isEmpty()) {
            this.drawString(
                this.fontRendererObj,
                I18n.format("axiomlib.selectWorld.search"),
                this.searchX + 6,
                39,
                0x808080);
        }
        // плейсхолдер, когда список пуст
        if (this.shown.isEmpty()) {
            int cy = (LIST_TOP + (this.height - 60)) / 2;
            if (this.allWorlds.isEmpty()) {
                this.drawCenteredString(
                    this.fontRendererObj,
                    I18n.format("axiomlib.selectWorld.empty"),
                    this.width / 2,
                    cy - 6,
                    0xC0C0C0);
                this.drawCenteredString(
                    this.fontRendererObj,
                    I18n.format("axiomlib.selectWorld.emptyHint"),
                    this.width / 2,
                    cy + 6,
                    0x808080);
            } else {
                // миры есть, но фильтр поиска ничего не нашёл
                this.drawCenteredString(
                    this.fontRendererObj,
                    I18n.format("axiomlib.selectWorld.noResults"),
                    this.width / 2,
                    cy,
                    0x808080);
            }
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        // тултипы поверх всего (не над открытым меню): приоритет у метки режима, иначе инфо превью
        if (!this.ctxOpen) {
            List<String> tip = this.hoveredModeTip != null ? java.util.Collections.singletonList(this.hoveredModeTip)
                : this.hoveredPreviewTip;
            if (tip != null && !tip.isEmpty()) {
                drawHoveringText(tip, mouseX, mouseY, this.fontRendererObj);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }
        }
        // короткое уведомление (тост) под заголовком
        if (this.toastText != null && System.currentTimeMillis() < this.toastUntil) {
            int tw = this.fontRendererObj.getStringWidth(this.toastText);
            int tx = (this.width - tw) / 2;
            drawRect(tx - 4, 24, tx + tw + 4, 36, 0xE0181820);
            drawRect(tx - 4, 24, tx + tw + 4, 25, 0xFF43D6C4);
            this.drawString(this.fontRendererObj, this.toastText, tx, 27, 0xFFFFFF);
        }
        // контекстное меню — самым верхним слоем
        drawContextMenu(mouseX, mouseY);
    }

    /** Прокручиваемый список миров. */
    @SideOnly(Side.CLIENT)
    class WorldList extends GuiSlot {

        WorldList() {
            super(
                GuiWorldSelectAxiom.this.mc,
                GuiWorldSelectAxiom.this.width,
                GuiWorldSelectAxiom.this.height,
                LIST_TOP,
                GuiWorldSelectAxiom.this.height - 60,
                36);
            this.func_148143_b(false); // отключаем ванильную рамку — рисуем свою карточку
        }

        @Override
        protected int getSize() {
            return GuiWorldSelectAxiom.this.shown.size();
        }

        @Override
        protected void elementClicked(int index, boolean doubleClick, int mouseX, int mouseY) {}

        @Override
        protected boolean isSelected(int index) {
            return index == GuiWorldSelectAxiom.this.selected;
        }

        @Override
        protected void drawBackground() {
            GuiWorldSelectAxiom.this.drawDefaultBackground();
            drawRect(0, 0, GuiWorldSelectAxiom.this.width, GuiWorldSelectAxiom.this.height, 0x88000000);
        }

        @Override
        protected int getContentHeight() {
            return getSize() * 36;
        }

        // широкая карточка: адаптивно, но не уже прежних 220 и не шире 420
        @Override
        public int getListWidth() {
            return Math.max(220, Math.min(this.width - 24, 420));
        }

        // скроллбар — сразу справа от расширенного списка
        @Override
        protected int getScrollBarX() {
            return this.width / 2 + getListWidth() / 2 + 5;
        }

        /** Доскроллить список так, чтобы запись index была полностью видна. */
        void scrollToVisible(int index) {
            int slotH = 36;
            int slotTop = index * slotH;
            int viewH = this.bottom - this.top;
            int cur = getAmountScrolled();
            if (slotTop < cur) {
                scrollBy(slotTop - cur);
            } else if (slotTop + slotH > cur + viewH) {
                scrollBy(slotTop + slotH - viewH - cur);
            }
        }

        @Override
        protected void drawSlot(int index, int x, int y, int slotHeight, Tessellator tess, int mouseX, int mouseY) {
            GuiWorldSelectAxiom outer = GuiWorldSelectAxiom.this;
            SaveFormatComparator w = outer.shown.get(index);
            net.minecraft.client.gui.FontRenderer fr = outer.fontRendererObj;

            // рамка выделения вокруг записи (ширина — по расширенному списку)
            int left = x - 2;
            int right = left + getListWidth();
            int top = y - 2;
            int bottom = y + 34;
            boolean hovered = mouseX >= left && mouseX <= right && mouseY >= top && mouseY < bottom;

            // тонкий разделитель внутри нижней кромки карточки (соседняя строка его не перекрывает)
            drawRect(left + 2, bottom - 1, right - 2, bottom, 0x22FFFFFF);

            if (isSelected(index)) {
                drawRect(left, top, right, bottom, 0x2243D6C4); // лёгкая бирюзовая заливка
                int c = 0xFF43D6C4; // фирменная бирюзовая рамка
                drawRect(left, top, right, top + 1, c);
                drawRect(left, bottom - 1, right, bottom, c);
                drawRect(left, top, left + 1, bottom, c);
                drawRect(right - 1, top, right, bottom, c);
            } else if (hovered) {
                drawRect(left, top, right, bottom, 0x1AFFFFFF);
            }

            // иконка 32x32 (метрики ванильного 1.12.2)
            int iconSize = 32;
            ResourceLocation icon = WorldIconManager.INSTANCE.get(w.getFileName());
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            outer.mc.getTextureManager()
                .bindTexture(icon != null ? icon : WORLD_ICON);
            func_152125_a(x, y, 0.0F, 0.0F, 64, 64, iconSize, iconSize, 64.0F, 64.0F);
            if (hovered) {
                drawRect(x, y, x + iconSize, y + iconSize, 0x66000000);
                double cx = x + iconSize / 2.0;
                double cy = y + iconSize / 2.0;
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                Tessellator te = Tessellator.instance;
                te.startDrawing(GL11.GL_TRIANGLES);
                te.setColorRGBA(255, 255, 255, 235);
                te.addVertex(cx - iconSize * 0.16, cy - iconSize * 0.2, 0.0);
                te.addVertex(cx - iconSize * 0.16, cy + iconSize * 0.2, 0.0);
                te.addVertex(cx + iconSize * 0.22, cy, 0.0);
                te.draw();
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }

            GL11.glDisable(GL11.GL_BLEND);

            // метки-уголки на превью (через drawRect — надёжно): хардкор — красный квадрат
            // справа сверху, читы — янтарный слева сверху; с тёмной обводкой для контраста
            boolean hard = !w.requiresConversion() && w.isHardcoreModeEnabled();
            boolean cheat = !w.requiresConversion() && !hard && w.getCheatsEnabled();
            ItemStack badge = hard ? new ItemStack(Items.skull, 1, 0)
                : cheat ? new ItemStack(Blocks.command_block) : null;
            if (badge != null) {
                int bx = hard ? x + iconSize - 13 : x + 1;
                int by = y + 1;
                // тёмная подложка-чип для контраста поверх пёстрого превью
                drawRect(bx - 1, by - 1, bx + 13, by + 13, 0xC8000000);
                GL11.glPushAttrib(
                    GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                        | GL11.GL_DEPTH_BUFFER_BIT
                        | GL11.GL_LIGHTING_BIT
                        | GL11.GL_CURRENT_BIT);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                RenderHelper.disableStandardItemLighting();
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glPushMatrix();
                GL11.glTranslatef(bx, by, 0.0F);
                GL11.glScalef(12.0F / 16.0F, 12.0F / 16.0F, 1.0F);
                outer.itemRender.renderItemIntoGUI(fr, outer.mc.getTextureManager(), badge, 0, 0);
                GL11.glPopMatrix();
                GL11.glPopAttrib();
                if (mouseX >= bx && mouseX < bx + 12 && mouseY >= by && mouseY < by + 12) {
                    outer.hoveredModeTip = I18n.format(hard ? "gameMode.hardcore" : "selectWorld.cheats");
                }
            }

            // наведение на превью — тултип с сидом и игровым временем
            if (mouseX >= x && mouseX < x + iconSize && mouseY >= y && mouseY < y + iconSize) {
                List<String> info = outer.worldInfo(w);
                if (!info.isEmpty()) {
                    outer.hoveredPreviewTip = info;
                }
            }

            // компоновка: строка 1 — имя, строка 2 — цветные метаданные, строка 3 — путь + версия
            int tx = x + 35;
            // ограничиваем зону контента, чтобы иконки режима держались рядом с текстом,
            // а не «висели» у скроллбара на широких/ультравайд экранах
            int textRight = Math.min(right - 6, tx + 300);

            // иконки режима (меч/трава/карта/череп + командный блок за читы),
            // справа от карточки, по вертикали по центру — резервируем под них место
            List<ItemStack> icons = outer.modeIcons(w);
            int iconsW = icons.isEmpty() ? 0 : icons.size() * 16 + (icons.size() - 1) * 2;
            int contentRight = icons.isEmpty() ? textRight : textRight - iconsW - 4;

            final String SEP = "  ·  ";

            // строка 1 — название мира (яркое, крупный акцент)
            outer.drawString(fr, fr.trimStringToWidth(outer.displayName(w), contentRight - tx), tx, y + 2, 0xFFFFFF);

            // строка 2 — дата · «сегодня/вчера» · Размер мира: <значение>
            String rel = outer.relativeDate(w);
            String size = formatSize(outer.worldSize(w));
            int mx = tx;
            mx = outer.drawSeg(fr, outer.lastPlayed(w), mx, y + 13, 0xC8CDD2); // дата — светло-серая
            if (!rel.isEmpty()) {
                mx = outer.drawSeg(fr, SEP, mx, y + 13, 0x585858);
                boolean today = rel.equals(I18n.format("axiomlib.date.today"));
                mx = outer.drawSeg(fr, rel, mx, y + 13, today ? 0x5BE0CF : 0x9AA0A6); // «сегодня» — бирюзовый
            }
            if (!size.isEmpty()) {
                mx = outer.drawSeg(fr, SEP, mx, y + 13, 0x585858);
                mx = outer.drawSeg(fr, I18n.format("axiomlib.selectWorld.sizeLabel") + " ", mx, y + 13, 0x808A90);
                mx = outer.drawSeg(fr, size, mx, y + 13, 0xC0B5FF); // размер — лавандовый
            }

            // строка 3 — Папка: <кликабельный путь>
            String folder = w.getFileName();
            int folderY = y + 22;
            String folderLabel = I18n.format("axiomlib.selectWorld.folderLabel") + " ";
            int labelW = fr.getStringWidth(folderLabel);
            String folderShown = fr.trimStringToWidth(folder, contentRight - tx - labelW);
            int folderW = fr.getStringWidth(folderShown);
            int pathX = tx + labelW;
            boolean folderHover = mouseX >= pathX && mouseX <= pathX + folderW
                && mouseY >= folderY
                && mouseY < folderY + 9;
            if (folderHover) {
                outer.hoveredFolder = folder;
            }
            outer.drawString(fr, folderLabel, tx, folderY, 0x707A80); // подпись — приглушённая
            outer.drawString(
                fr,
                folderHover ? EnumChatFormatting.UNDERLINE + folderShown : folderShown,
                pathX,
                folderY,
                folderHover ? 0xFFD873 : 0xE0A94F); // путь — янтарный, при наведении ярче

            // рендер иконок предметов — полностью изолируем GL-состояние,
            // иначе рендер 3D-блоков «пачкает» блендинг/глубину/цвет соседних строк
            if (!icons.isEmpty()) {
                int iy = y + 9;
                int ix = textRight - iconsW;
                List<String> labels = outer.modeLabels(w);
                GL11.glPushAttrib(
                    GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                        | GL11.GL_DEPTH_BUFFER_BIT
                        | GL11.GL_LIGHTING_BIT
                        | GL11.GL_CURRENT_BIT);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                // без направленного освещения — все грани блоков в полную яркость текстуры
                RenderHelper.disableStandardItemLighting();
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                for (int i = 0; i < icons.size(); i++) {
                    outer.itemRender.renderItemIntoGUI(fr, outer.mc.getTextureManager(), icons.get(i), ix, iy);
                    // тултип: курсор над иконкой -> запоминаем подпись, рисуем в drawScreen поверх всего
                    if (mouseX >= ix && mouseX < ix + 16 && mouseY >= iy && mouseY < iy + 16 && i < labels.size()) {
                        outer.hoveredModeTip = labels.get(i);
                    }
                    ix += 18;
                }
                GL11.glPopAttrib();
            }
        }
    }
}
