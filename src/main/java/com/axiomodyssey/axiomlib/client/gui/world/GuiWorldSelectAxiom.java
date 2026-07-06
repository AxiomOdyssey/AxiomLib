package com.axiomodyssey.axiomlib.client.gui.world;

import java.awt.Desktop;
import java.io.File;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import net.minecraft.client.AnvilConverterException;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiCreateWorld;
import net.minecraft.client.gui.GuiErrorScreen;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiYesNo;
import net.minecraft.client.gui.GuiYesNoCallback;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.storage.ISaveFormat;
import net.minecraft.world.storage.SaveFormatComparator;

import org.lwjgl.input.Keyboard;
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

    private GuiTextField searchField;
    private WorldList list;
    private GuiButton playButton;
    private GuiButton editButton;
    private GuiButton deleteButton;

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

        this.searchField = new GuiTextField(this.fontRendererObj, this.width / 2 - 110, 34, 220, 18);
        this.searchField.setMaxStringLength(64);
        this.searchField.setFocused(true);

        this.list = new WorldList();
        this.list.registerScrollButtons(4, 5);

        this.buttonList.clear();
        this.buttonList.add(
            this.playButton = new GuiButton(
                1,
                this.width / 2 - 154,
                this.height - 52,
                150,
                20,
                I18n.format("selectWorld.select")));
        this.buttonList
            .add(new GuiButton(3, this.width / 2 + 4, this.height - 52, 150, 20, I18n.format("selectWorld.create")));
        this.buttonList.add(
            this.editButton = new GuiButton(
                6,
                this.width / 2 - 154,
                this.height - 28,
                100,
                20,
                I18n.format("selectWorld.rename")));
        this.buttonList.add(
            this.deleteButton = new GuiButton(
                2,
                this.width / 2 - 50,
                this.height - 28,
                100,
                20,
                I18n.format("selectWorld.delete")));
        this.buttonList
            .add(new GuiButton(0, this.width / 2 + 54, this.height - 28, 100, 20, I18n.format("gui.cancel")));

        applyFilter();
    }

    private void loadWorlds() throws AnvilConverterException {
        ISaveFormat saveFormat = this.mc.getSaveLoader();
        List<SaveFormatComparator> saves = saveFormat.getSaveList();
        Collections.sort(saves);
        this.allWorlds.clear();
        this.allWorlds.addAll(saves);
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
        }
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
                if (this.selected >= 0 && this.selected < this.shown.size()) {
                    this.pendingDelete = true;
                    String name = displayName(this.shown.get(this.selected));
                    this.mc.displayGuiScreen(
                        new GuiYesNo(
                            this,
                            I18n.format("selectWorld.deleteQuestion"),
                            "'" + name + "' " + I18n.format("selectWorld.deleteWarning"),
                            I18n.format("selectWorld.deleteButton"),
                            I18n.format("gui.cancel"),
                            this.selected));
                }
                break;
            case 3:
                this.mc.displayGuiScreen(new GuiCreateWorld(this));
                break;
            case 6:
                if (this.selected >= 0 && this.selected < this.shown.size()) {
                    this.mc.displayGuiScreen(
                        new GuiRenameWorldAxiom(
                            this,
                            this.shown.get(this.selected)
                                .getFileName()));
                }
                break;
            default:
                break;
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
                saveFormat.deleteWorldDirectory(
                    this.shown.get(id)
                        .getFileName());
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

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (this.searchField != null && this.searchField.textboxKeyTyped(typedChar, keyCode)) {
            applyFilter();
        } else {
            super.keyTyped(typedChar, keyCode);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (this.searchField != null) {
            this.searchField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (mouseButton != 0 || this.list == null) {
            return;
        }
        // клик по кликабельному пути к папке
        if (this.hoveredFolder != null) {
            openWorldFolder(this.hoveredFolder);
            return;
        }
        int idx = this.list.func_148124_c(mouseX, mouseY);
        if (idx >= 0 && idx < this.shown.size()) {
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
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (this.searchField != null) {
            this.searchField.updateCursorCounter();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.hoveredFolder = null; // будет выставлен в drawSlot, если курсор над путём
        this.list.drawScreen(mouseX, mouseY, partialTicks);
        this.drawCenteredString(this.fontRendererObj, this.title, this.width / 2, 14, 0xFFFFFF);
        this.searchField.drawTextBox();
        if (this.searchField.getText()
            .isEmpty()) {
            this.drawString(
                this.fontRendererObj,
                I18n.format("axiomlib.selectWorld.search"),
                this.width / 2 - 104,
                39,
                0x808080);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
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

        @Override
        protected void drawSlot(int index, int x, int y, int slotHeight, Tessellator tess, int mouseX, int mouseY) {
            GuiWorldSelectAxiom outer = GuiWorldSelectAxiom.this;
            SaveFormatComparator w = outer.shown.get(index);
            net.minecraft.client.gui.FontRenderer fr = outer.fontRendererObj;

            // рамка выделения вокруг записи
            int left = x - 2;
            int right = x + 218;
            int top = y - 2;
            int bottom = y + 34;
            boolean hovered = mouseX >= left && mouseX <= right && mouseY >= top && mouseY < bottom;

            if (isSelected(index)) {
                drawRect(left, top, right, bottom, 0x50000000);
                int c = 0xFFFFFFFF;
                drawRect(left, top, right, top + 1, c);
                drawRect(left, bottom - 1, right, bottom, c);
                drawRect(left, top, left + 1, bottom, c);
                drawRect(right - 1, top, right, bottom, c);
            } else if (hovered) {
                drawRect(left, top, right, bottom, 0x33FFFFFF);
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

            // текст по метрикам 1.12.2: имя y+1, папка(дата) y+12, режим/версия y+21
            int tx = x + 35;
            int textRight = right - 4;

            outer.drawString(fr, fr.trimStringToWidth(outer.displayName(w), textRight - tx), tx, y + 1, 0xFFFFFF);

            String folder = w.getFileName();
            String suffix = " (" + outer.lastPlayed(w) + ")";
            String folderShown = fr.trimStringToWidth(folder, textRight - tx - fr.getStringWidth(suffix));
            int folderY = y + 12;
            int folderW = fr.getStringWidth(folderShown);
            boolean folderHover = mouseX >= tx && mouseX <= tx + folderW && mouseY >= folderY && mouseY < folderY + 9;
            if (folderHover) {
                outer.hoveredFolder = folder;
            }
            // папка — золотистая (официальный MC gold), чтобы показать кликабельность
            outer.drawString(
                fr,
                folderHover ? EnumChatFormatting.UNDERLINE + folderShown : folderShown,
                tx,
                folderY,
                folderHover ? 0xFFFF55 : 0xFFAA00);
            outer.drawString(fr, suffix, tx + folderW, folderY, 0x808080);

            String line3 = outer.gameMode(w) + ", " + I18n.format("axiomlib.selectWorld.version") + " 1.7.10";
            outer.drawString(fr, fr.trimStringToWidth(line3, textRight - tx), tx, y + 21, 0x808080);
        }
    }
}
