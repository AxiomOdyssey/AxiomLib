package com.axiomodyssey.axiomlib.client.gui.world;

import java.io.File;
import java.io.FileInputStream;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Mouse;

import com.axiomodyssey.axiomlib.AxiomLib;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Экран корзины: показывает миры из saves/.trash, позволяет восстановить их
 * обратно в saves или стереть окончательно. Открывается с экрана выбора мира.
 */
@SideOnly(Side.CLIENT)
public class GuiTrashAxiom extends GuiScreen {

    private static final int LIST_TOP = 34;

    private final GuiScreen parent;
    private final File trashDir;
    private final DateFormat dateFormat = new SimpleDateFormat("dd.MM.yyyy  HH:mm");

    private final List<String> folders = new ArrayList<String>(); // имена папок в .trash
    private final List<String> names = new ArrayList<String>(); // отображаемые имена
    private final List<Long> times = new ArrayList<Long>(); // время удаления (mtime)

    private TrashList list;
    private GuiButton restoreButton;
    private GuiButton deleteButton;
    private int selected = -1;

    public GuiTrashAxiom(GuiScreen parent, File savesDir) {
        this.parent = parent;
        this.trashDir = new File(savesDir, ".trash");
    }

    @Override
    public void initGui() {
        scan();
        this.list = new TrashList();
        this.list.registerScrollButtons(4, 5);

        int col0 = this.width / 2 - 154;
        int col1 = this.width / 2 - 50;
        int col2 = this.width / 2 + 54;
        int row = this.height - 28;
        this.buttonList.clear();
        this.buttonList
            .add(this.restoreButton = new GuiButton(1, col0, row, 100, 20, I18n.format("axiomlib.trash.restore")));
        this.buttonList
            .add(this.deleteButton = new GuiButton(2, col1, row, 100, 20, I18n.format("axiomlib.trash.deleteForever")));
        this.buttonList.add(new GuiButton(0, col2, row, 100, 20, I18n.format("axiomlib.trash.back")));
        updateButtons();
    }

    private void scan() {
        this.folders.clear();
        this.names.clear();
        this.times.clear();
        File[] dirs = this.trashDir.listFiles();
        if (dirs == null) {
            return;
        }
        for (File d : dirs) {
            File level = new File(d, "level.dat");
            if (!d.isDirectory() || !level.exists()) {
                continue;
            }
            String display = d.getName();
            try {
                FileInputStream in = new FileInputStream(level);
                try {
                    String ln = CompressedStreamTools.readCompressed(in)
                        .getCompoundTag("Data")
                        .getString("LevelName");
                    if (ln != null && !ln.isEmpty()) {
                        display = ln;
                    }
                } finally {
                    in.close();
                }
            } catch (Exception ignored) {
                // оставим имя папки
            }
            this.folders.add(d.getName());
            this.names.add(display);
            this.times.add(level.lastModified());
        }
    }

    private void updateButtons() {
        boolean valid = this.selected >= 0 && this.selected < this.folders.size();
        this.restoreButton.enabled = valid;
        this.deleteButton.enabled = valid;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 0:
                this.mc.displayGuiScreen(this.parent);
                break;
            case 1:
                restore(this.selected);
                break;
            case 2:
                deleteForever(this.selected);
                break;
            default:
                break;
        }
    }

    private void restore(int index) {
        if (index < 0 || index >= this.folders.size()) {
            return;
        }
        File src = new File(this.trashDir, this.folders.get(index));
        File saves = this.trashDir.getParentFile();
        // убираем добавленный при удалении суффикс "-<таймстамп>"
        String base = this.folders.get(index)
            .replaceFirst("-\\d{13,}$", "");
        File dst = new File(saves, base);
        int n = 2;
        while (dst.exists()) {
            dst = new File(saves, base + " " + n);
            n++;
        }
        if (!src.renameTo(dst)) {
            AxiomLib.LOG.warn("Не удалось восстановить мир из корзины: " + src.getName());
        }
        this.selected = -1;
        initGui();
    }

    private void deleteForever(int index) {
        if (index < 0 || index >= this.folders.size()) {
            return;
        }
        deleteRecursively(new File(this.trashDir, this.folders.get(index)));
        this.selected = -1;
        initGui();
    }

    private static void deleteRecursively(File f) {
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteRecursively(c);
            }
        }
        if (!f.delete()) {
            AxiomLib.LOG.warn("Не удалось удалить: " + f.getAbsolutePath());
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.list.drawScreen(mouseX, mouseY, partialTicks);
        drawCenteredString(
            this.fontRendererObj,
            I18n.format("axiomlib.trash.title", this.folders.size()),
            this.width / 2,
            14,
            0xFFFFFF);
        if (this.folders.isEmpty()) {
            drawCenteredString(
                this.fontRendererObj,
                I18n.format("axiomlib.trash.empty"),
                this.width / 2,
                (LIST_TOP + this.height - 40) / 2,
                0x808080);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int dw = Mouse.getEventDWheel();
        if (dw != 0 && this.list != null) {
            this.list.scrollBy(dw < 0 ? 18 : -18);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton == 0 && this.list != null) {
            int idx = this.list.func_148124_c(mouseX, mouseY);
            if (idx >= 0 && idx < this.folders.size()) {
                this.selected = idx;
                updateButtons();
            }
        }
    }

    /** Список удалённых миров. */
    @SideOnly(Side.CLIENT)
    class TrashList extends GuiSlot {

        TrashList() {
            super(
                GuiTrashAxiom.this.mc,
                GuiTrashAxiom.this.width,
                GuiTrashAxiom.this.height,
                LIST_TOP,
                GuiTrashAxiom.this.height - 36,
                26);
        }

        @Override
        protected int getSize() {
            return GuiTrashAxiom.this.folders.size();
        }

        @Override
        protected void elementClicked(int index, boolean doubleClick, int mouseX, int mouseY) {
            GuiTrashAxiom.this.selected = index;
            updateButtons();
        }

        @Override
        protected boolean isSelected(int index) {
            return index == GuiTrashAxiom.this.selected;
        }

        @Override
        protected void drawBackground() {}

        @Override
        public int getListWidth() {
            return Math.max(220, Math.min(this.width - 24, 420));
        }

        @Override
        protected int getScrollBarX() {
            return this.width / 2 + getListWidth() / 2 + 5;
        }

        @Override
        protected void drawSlot(int index, int x, int y, int slotH, Tessellator tess, int mouseX, int mouseY) {
            int left = x - 2;
            int right = left + getListWidth();
            if (isSelected(index)) {
                drawRect(left, y - 2, right, y + 24, 0x2243D6C4);
                int c = 0xFF43D6C4;
                drawRect(left, y - 2, right, y - 1, c);
                drawRect(left, y + 23, right, y + 24, c);
                drawRect(left, y - 2, left + 1, y + 24, c);
                drawRect(right - 1, y - 2, right, y + 24, c);
            }
            GuiTrashAxiom.this.drawString(
                GuiTrashAxiom.this.fontRendererObj,
                GuiTrashAxiom.this.fontRendererObj
                    .trimStringToWidth(GuiTrashAxiom.this.names.get(index), right - x - 6),
                x + 2,
                y + 2,
                0xFFFFFF);
            String sub = EnumChatFormatting.GRAY + GuiTrashAxiom.this.folders.get(index)
                + "    "
                + I18n.format(
                    "axiomlib.trash.deletedAt",
                    GuiTrashAxiom.this.dateFormat.format(new Date(GuiTrashAxiom.this.times.get(index))));
            GuiTrashAxiom.this.drawString(
                GuiTrashAxiom.this.fontRendererObj,
                GuiTrashAxiom.this.fontRendererObj.trimStringToWidth(sub, right - x - 6),
                x + 2,
                y + 13,
                0x9AA0A6);
        }
    }
}
