package com.axiomodyssey.axiomlib.client.gui.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiCreateWorld;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.storage.WorldInfo;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Современный экран создания мира в стиле Axiom Odyssey: поле сида и кнопка
 * «Случайно» прямо на экране, переключатель типа мира, читов и бонус-сундука
 * без захода в «Дополнительные настройки». Логика создания повторяет ванильный
 * {@link GuiCreateWorld}, но через публичный API (переживает реобфускацию).
 */
// Наследуемся от ванильного GuiCreateWorld: экраны настройки генерации
// (суперплоский, настраиваемый мир) кастуют родителя к GuiCreateWorld и
// пишут результат в его публичное поле field_146334_a (generatorOptions).
@SideOnly(Side.CLIENT)
public class GuiCreateWorldAxiom extends GuiCreateWorld {

    private static final int ACCENT = 0xFF43D6C4;

    private final GuiScreen parent;
    private final RenderItem itemRender = new RenderItem();

    private GuiTextField nameField;
    private GuiTextField seedField;

    private GuiButton createButton;
    private GuiButton modeButton;
    private GuiButton typeButton;
    private GuiButton cheatsButton;
    private GuiButton bonusButton;
    private GuiButton customizeButton;
    private GuiButton cancelButton;
    private GuiButton randomNameButton;

    // состояние (может быть предзаполнено из существующего мира — «Пересоздать»)
    private String pendingName = I18n.format("selectWorld.newWorld");
    private String pendingSeed = "";
    private String gameMode = "survival"; // survival | hardcore | creative
    private int worldTypeIndex = 0;
    private boolean mapFeatures = true;
    private boolean allowCheats = false;
    private boolean bonusChest = false;
    private boolean cheatsTouched = false;

    private String folderName = "";
    private boolean creating = false;
    private int top; // верхний якорь блока формы (адаптивно центрируется)
    private int panelBottom; // нижняя граница панели (зависит от видимости «Настроить»)

    public GuiCreateWorldAxiom(GuiScreen parent) {
        super(parent);
        this.parent = parent;
    }

    /** Заполнить поля из существующего мира (аналог vanilla func_146318_a). */
    public void copyFromWorld(WorldInfo info) {
        this.pendingName = I18n.format("selectWorld.newWorld.copyOf", info.getWorldName());
        this.pendingSeed = String.valueOf(info.getSeed());
        this.worldTypeIndex = info.getTerrainType()
            .getWorldTypeID();
        this.field_146334_a = info.getGeneratorOptions();
        this.mapFeatures = info.isMapFeaturesEnabled();
        this.allowCheats = info.areCommandsAllowed();
        this.cheatsTouched = true;
        if (info.isHardcoreModeEnabled()) {
            this.gameMode = "hardcore";
        } else if (info.getGameType()
            .isCreative()) {
                this.gameMode = "creative";
            } else {
                this.gameMode = "survival";
            }
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        int cx = this.width / 2;
        int left = cx - 155;
        // блок формы центрируется по высоте окна (адаптив под оконный режим);
        // высота считается по максимальному варианту (с кнопкой «Настроить»)
        this.top = Math.max(28, (this.height - 200) / 2 + 20);
        int t = this.top;

        this.nameField = new GuiTextField(this.fontRendererObj, left, t + 16, 282, 20);
        this.nameField.setFocused(true);
        this.nameField.setMaxStringLength(64);
        this.nameField.setText(this.pendingName);

        this.seedField = new GuiTextField(this.fontRendererObj, left, t + 69, 235, 20);
        this.seedField.setText(this.pendingSeed);

        this.buttonList.clear();
        // случайное имя мира (иконка бирки) рядом с полем названия
        this.buttonList.add(this.randomNameButton = new GuiButton(11, left + 286, t + 16, 24, 20, ""));
        // сид: кнопка «Случайно»
        this.buttonList.add(new GuiButton(10, cx + 85, t + 69, 70, 20, I18n.format("axiomlib.createWorld.random")));
        // режим игры (с иконкой) слева, тип мира справа
        this.buttonList.add(this.modeButton = new GuiButton(2, left, t + 100, 150, 20, ""));
        this.buttonList.add(this.typeButton = new GuiButton(4, cx + 5, t + 100, 150, 20, ""));
        // читы слева, бонус-сундук справа
        this.buttonList.add(this.cheatsButton = new GuiButton(5, left, t + 124, 150, 20, ""));
        this.buttonList.add(this.bonusButton = new GuiButton(6, cx + 5, t + 124, 150, 20, ""));
        // настройка генерации (для суперплоского / настраиваемого мира)
        this.buttonList.add(
            this.customizeButton = new GuiButton(8, left, t + 148, 310, 20, I18n.format("selectWorld.customizeType")));
        // создать / отмена — Y выставляется в relayout()
        this.buttonList
            .add(this.createButton = new GuiButton(0, left, t + 178, 150, 20, I18n.format("selectWorld.create")));
        this.buttonList.add(this.cancelButton = new GuiButton(1, cx + 5, t + 178, 150, 20, I18n.format("gui.cancel")));

        updateFolder();
        updateLabels();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        this.nameField.updateCursorCounter();
        this.seedField.updateCursorCounter();
    }

    private void updateFolder() {
        String sanitized = this.nameField.getText()
            .trim()
            .replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_");
        if (sanitized.isEmpty()) {
            sanitized = "World";
        }
        // ванильный хелпер обходит зарезервированные имена, но дедуп делает уродливым
        // хвостовым дефисом — срезаем его и дедупим по-человечески («… 2», «… 3»)
        String base = GuiCreateWorld.func_146317_a(this.mc.getSaveLoader(), sanitized)
            .replaceAll("-+$", "");
        String candidate = base;
        int n = 2;
        while (this.mc.getSaveLoader()
            .getWorldInfo(candidate) != null) {
            candidate = base + " " + n;
            n++;
        }
        this.folderName = candidate;
    }

    private void updateLabels() {
        boolean hardcore = this.gameMode.equals("hardcore");
        // режим (текст сдвинут вправо под иконку)
        this.modeButton.displayString = "    " + I18n.format("selectWorld.gameMode." + this.gameMode);
        WorldType type = WorldType.worldTypes[this.worldTypeIndex];
        // тип мира (текст сдвинут вправо под иконку)
        this.typeButton.displayString = "    " + I18n.format(type.getTranslateName());
        // читы (цветное состояние, с отступом под иконку)
        this.cheatsButton.enabled = !hardcore;
        this.cheatsButton.displayString = "    " + I18n.format("axiomlib.createWorld.cheats")
            + ": "
            + toggle(this.allowCheats && !hardcore);
        // бонус-сундук
        this.bonusButton.enabled = !hardcore;
        this.bonusButton.displayString = "    " + I18n.format("axiomlib.createWorld.bonus")
            + ": "
            + toggle(this.bonusChest && !hardcore);
        // кнопка настройки генерации — только для настраиваемых типов мира
        this.customizeButton.visible = type.isCustomizable();

        this.createButton.enabled = this.nameField.getText()
            .trim()
            .length() > 0;
        relayout();
    }

    /** Пересчитывает позицию кнопки «Настроить» / «Создать»/«Отмена» и низ панели. */
    private void relayout() {
        int y = this.top + 148; // сразу под рядом «читы/бонус»
        if (this.customizeButton.visible) {
            this.customizeButton.yPosition = y;
            y += 26;
        }
        this.createButton.yPosition = y;
        this.cancelButton.yPosition = y;
        this.panelBottom = y + 28;
    }

    private static String toggle(boolean on) {
        return on ? "§a" + I18n.format("options.on") : "§7" + I18n.format("options.off");
    }

    private ItemStack modeIcon() {
        if (this.gameMode.equals("creative")) {
            return new ItemStack(Blocks.grass);
        }
        if (this.gameMode.equals("hardcore")) {
            return new ItemStack(Items.skull, 1, 1); // череп визера
        }
        return new ItemStack(Items.iron_sword);
    }

    private ItemStack typeIcon() {
        WorldType wt = WorldType.worldTypes[this.worldTypeIndex];
        if (wt == WorldType.FLAT) {
            return new ItemStack(Blocks.stone_slab); // плоскость
        }
        if (wt == WorldType.LARGE_BIOMES) {
            return new ItemStack(Blocks.log); // крупные биомы
        }
        if (wt == WorldType.AMPLIFIED) {
            return new ItemStack(Blocks.stone); // горы
        }
        return new ItemStack(Blocks.grass); // обычный / прочее
    }

    private static final String[] NAME_ADJ = { "Прыгучий", "Солнечный", "Туманный", "Дикий", "Древний", "Зелёный",
        "Снежный", "Огненный", "Тихий", "Быстрый", "Забытый", "Лазурный", "Грозовой", "Мшистый" };
    private static final String[] NAME_NOUN = { "кот", "мир", "остров", "лес", "предел", "рассвет", "утёс", "простор",
        "край", "берег", "склон", "оазис", "рубеж", "приют" };

    private static String randomName() {
        Random r = new Random();
        return NAME_ADJ[r.nextInt(NAME_ADJ.length)] + " " + NAME_NOUN[r.nextInt(NAME_NOUN.length)];
    }

    /** Рисует уменьшённую (~13px) иконку предмета в GUI с изоляцией GL-состояния. */
    private void drawIcon(ItemStack stack, int x, int y) {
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
        GL11.glTranslatef(x, y, 0.0F);
        GL11.glScalef(ICON_SCALE, ICON_SCALE, 1.0F);
        this.itemRender.renderItemIntoGUI(this.fontRendererObj, this.mc.getTextureManager(), stack, 0, 0);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    // масштаб иконок на кнопках и координата иконки внутри кнопки высотой 20px
    private static final float ICON_SCALE = 0.8F; // 16 → ~12.8px
    private static final int ICON_X = 7;
    private static final int ICON_Y = 4;

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) {
            return;
        }
        switch (button.id) {
            case 0:
                createWorld();
                break;
            case 1:
                this.mc.displayGuiScreen(this.parent);
                break;
            case 2:
                cycleMode();
                break;
            case 4:
                cycleWorldType();
                break;
            case 5:
                this.cheatsTouched = true;
                this.allowCheats = !this.allowCheats;
                updateLabels();
                break;
            case 6:
                this.bonusChest = !this.bonusChest;
                updateLabels();
                break;
            case 8:
                // открыть ванильный экран настройки генерации; результат вернётся
                // в this.field_146334_a (родитель кастуется к GuiCreateWorld)
                WorldType.worldTypes[this.worldTypeIndex].onCustomizeButton(this.mc, this);
                break;
            case 10:
                this.seedField.setText(String.valueOf(new Random().nextLong()));
                this.pendingSeed = this.seedField.getText();
                break;
            case 11:
                this.nameField.setText(randomName());
                this.nameField.setFocused(true);
                this.nameField.setCursorPositionEnd();
                this.pendingName = this.nameField.getText();
                updateFolder();
                updateLabels();
                break;
            default:
                break;
        }
    }

    private void cycleMode() {
        if (this.gameMode.equals("survival")) {
            this.gameMode = "hardcore";
            if (!this.cheatsTouched) {
                this.allowCheats = false;
            }
        } else if (this.gameMode.equals("hardcore")) {
            this.gameMode = "creative";
            if (!this.cheatsTouched) {
                this.allowCheats = true;
            }
        } else {
            this.gameMode = "survival";
            if (!this.cheatsTouched) {
                this.allowCheats = false;
            }
        }
        updateLabels();
    }

    private void cycleWorldType() {
        do {
            this.worldTypeIndex++;
            if (this.worldTypeIndex >= WorldType.worldTypes.length) {
                this.worldTypeIndex = 0;
            }
        } while (WorldType.worldTypes[this.worldTypeIndex] == null
            || !WorldType.worldTypes[this.worldTypeIndex].getCanBeCreated());
        this.field_146334_a = "";
        updateLabels();
    }

    private void createWorld() {
        this.mc.displayGuiScreen(null);
        if (this.creating) {
            return;
        }
        this.creating = true;

        long seed = new Random().nextLong();
        String s = this.seedField.getText();
        if (s != null && !s.trim()
            .isEmpty()) {
            try {
                long parsed = Long.parseLong(s.trim());
                if (parsed != 0L) {
                    seed = parsed;
                }
            } catch (NumberFormatException e) {
                seed = s.hashCode();
            }
        }

        WorldType type = WorldType.worldTypes[this.worldTypeIndex];
        type.onGUICreateWorldPress();

        boolean hardcore = this.gameMode.equals("hardcore");
        WorldSettings.GameType gt = WorldSettings.GameType.getByName(this.gameMode);
        WorldSettings settings = new WorldSettings(seed, gt, this.mapFeatures, hardcore, type);
        settings.func_82750_a(this.field_146334_a == null ? "" : this.field_146334_a);
        if (this.bonusChest && !hardcore) {
            settings.enableBonusChest();
        }
        if (this.allowCheats && !hardcore) {
            settings.enableCommands();
        }
        this.mc.launchIntegratedServer(
            this.folderName,
            this.nameField.getText()
                .trim(),
            settings);
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (this.nameField.textboxKeyTyped(typedChar, keyCode)) {
            this.pendingName = this.nameField.getText();
            updateFolder();
            updateLabels();
        } else if (this.seedField.textboxKeyTyped(typedChar, keyCode)) {
            this.pendingSeed = this.seedField.getText();
        } else if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            if (this.createButton.enabled) {
                createWorld();
            }
        } else if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        // ручная диспетчеризация кнопок (не зовём super — это ванильный
        // GuiCreateWorld, чей mouseClicked обращается к несозданным полям)
        if (mouseButton == 0) {
            for (int i = 0; i < this.buttonList.size(); i++) {
                GuiButton b = (GuiButton) this.buttonList.get(i);
                if (b.mousePressed(this.mc, mouseX, mouseY)) {
                    b.func_146113_a(this.mc.getSoundHandler());
                    actionPerformed(b);
                    break;
                }
            }
        }
        this.nameField.mouseClicked(mouseX, mouseY, mouseButton);
        this.seedField.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        int cx = this.width / 2;
        int left = cx - 155;

        int t = this.top;

        // --- карточка-панель под формой ---
        int px1 = cx - 172;
        int px2 = cx + 172;
        int py1 = t;
        int py2 = this.panelBottom;
        drawRect(px1, py1, px2, py2, 0xC00E0E12); // тёмная подложка
        drawRect(px1, py1, px2, py1 + 2, ACCENT); // акцентная кромка сверху
        // тонкая рамка
        drawRect(px1, py1 + 2, px1 + 1, py2, 0x22FFFFFF);
        drawRect(px2 - 1, py1 + 2, px2, py2, 0x22FFFFFF);
        drawRect(px1, py2 - 1, px2, py2, 0x22FFFFFF);

        // заголовок
        drawCenteredString(this.fontRendererObj, I18n.format("selectWorld.create"), cx, t - 23, 0xFFFFFF);
        drawRect(cx - 42, t - 10, cx + 42, t - 9, ACCENT);

        // название
        drawString(this.fontRendererObj, I18n.format("selectWorld.enterName"), left, t + 7, ACCENT);
        this.nameField.drawTextBox();
        drawString(
            this.fontRendererObj,
            I18n.format("selectWorld.resultFolder") + " " + this.folderName,
            left,
            t + 40,
            0x7A7A82);

        // сид + живая подсказка «текст → сид <хеш>»
        drawString(this.fontRendererObj, I18n.format("axiomlib.createWorld.seedLabel"), left, t + 57, ACCENT);
        String seedTxt = this.seedField.getText()
            .trim();
        if (!seedTxt.isEmpty() && !isNumericSeed(seedTxt)) {
            String hint = I18n.format("axiomlib.createWorld.seedText", (long) seedTxt.hashCode());
            int hx = left + this.fontRendererObj.getStringWidth(I18n.format("axiomlib.createWorld.seedLabel")) + 8;
            drawString(this.fontRendererObj, hint, hx, t + 57, 0x7A7A82);
        }
        this.seedField.drawTextBox();
        // плейсхолдер в пустом поле сида
        if (seedTxt.isEmpty() && !this.seedField.isFocused()) {
            drawString(this.fontRendererObj, I18n.format("axiomlib.createWorld.seedHint"), left + 4, t + 75, 0x555560);
        }

        // разделитель перед параметрами мира
        drawRect(left, t + 93, cx + 155, t + 94, 0x1AFFFFFF);

        // рисуем кнопки вручную (super — ванильный GuiCreateWorld, рисует своё)
        for (int i = 0; i < this.buttonList.size(); i++) {
            ((GuiButton) this.buttonList.get(i)).drawButton(this.mc, mouseX, mouseY);
        }

        // акцент «Создать» — зелёная рамка (primary), ярче при наведении
        boolean createHover = this.createButton.enabled && inside(this.createButton, mouseX, mouseY);
        drawBorder(this.createButton, createHover ? 0xFF5FE08A : 0xFF3FBF6A);
        if (createHover) {
            drawRect(
                this.createButton.xPosition,
                this.createButton.yPosition,
                this.createButton.xPosition + 150,
                this.createButton.yPosition + 20,
                0x2240E080);
        }

        // красный чип-фон точно под иконкой хардкора — «опасный режим»
        // (совпадает с footprint иконки ~13px, поэтому не торчит рамкой)
        if (this.gameMode.equals("hardcore")) {
            int ix = this.modeButton.xPosition + ICON_X;
            int iy = this.modeButton.yPosition + ICON_Y;
            drawRect(ix, iy, ix + 13, iy + 13, 0xFFB02A2A);
        }

        // иконки на всех кнопках-параметрах и кнопке случайного имени
        drawIcon(modeIcon(), this.modeButton.xPosition + ICON_X, this.modeButton.yPosition + ICON_Y);
        drawIcon(typeIcon(), this.typeButton.xPosition + ICON_X, this.typeButton.yPosition + ICON_Y);
        drawIcon(
            new ItemStack(Blocks.command_block),
            this.cheatsButton.xPosition + ICON_X,
            this.cheatsButton.yPosition + ICON_Y);
        drawIcon(
            new ItemStack(Items.diamond),
            this.bonusButton.xPosition + ICON_X,
            this.bonusButton.yPosition + ICON_Y);
        drawIcon(
            new ItemStack(Items.name_tag),
            this.randomNameButton.xPosition + 6,
            this.randomNameButton.yPosition + ICON_Y);

        // тултипы режима и типа мира (рисуются последними — поверх всего)
        if (inside(this.modeButton, mouseX, mouseY)) {
            List<String> tip = new ArrayList<String>();
            tip.add("§f" + I18n.format("selectWorld.gameMode." + this.gameMode));
            tip.add("§7" + I18n.format("selectWorld.gameMode." + this.gameMode + ".line1"));
            tip.add("§7" + I18n.format("selectWorld.gameMode." + this.gameMode + ".line2"));
            func_146283_a(tip, mouseX, mouseY);
        } else if (inside(this.typeButton, mouseX, mouseY)) {
            WorldType wt = WorldType.worldTypes[this.worldTypeIndex];
            List<String> tip = new ArrayList<String>();
            tip.add("§f" + I18n.format(wt.getTranslateName()));
            if (wt.showWorldInfoNotice()) {
                tip.add("§7" + I18n.format(wt.func_151359_c()));
            }
            func_146283_a(tip, mouseX, mouseY);
        }
    }

    /** Курсор внутри прямоугольника кнопки (ширина/высота фиксированы для наших кнопок). */
    private static boolean inside(GuiButton b, int mouseX, int mouseY) {
        int w = b == null ? 0 : 150;
        return mouseX >= b.xPosition && mouseX < b.xPosition + w && mouseY >= b.yPosition && mouseY < b.yPosition + 20;
    }

    private void drawBorder(GuiButton b, int color) {
        int x1 = b.xPosition;
        int y1 = b.yPosition;
        int x2 = x1 + 150;
        int y2 = y1 + 20;
        drawRect(x1, y1, x2, y1 + 1, color);
        drawRect(x1, y2 - 1, x2, y2, color);
        drawRect(x1, y1, x1 + 1, y2, color);
        drawRect(x2 - 1, y1, x2, y2, color);
    }

    private static boolean isNumericSeed(String s) {
        try {
            Long.parseLong(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
