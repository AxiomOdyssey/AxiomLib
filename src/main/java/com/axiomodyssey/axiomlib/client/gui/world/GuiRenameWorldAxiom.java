package com.axiomodyssey.axiomlib.client.gui.world;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.world.storage.ISaveFormat;
import net.minecraft.world.storage.WorldInfo;

import org.lwjgl.input.Keyboard;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Экран переименования мира в стиле Axiom Odyssey. */
@SideOnly(Side.CLIENT)
public class GuiRenameWorldAxiom extends GuiScreen {

    private final GuiScreen parentScreen;
    private final String folder;
    private GuiTextField nameField;
    private GuiButton saveButton;

    public GuiRenameWorldAxiom(GuiScreen parent, String folder) {
        this.parentScreen = parent;
        this.folder = folder;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        String current = this.folder;
        ISaveFormat saveFormat = this.mc.getSaveLoader();
        WorldInfo info = saveFormat.getWorldInfo(this.folder);
        if (info != null && info.getWorldName() != null) {
            current = info.getWorldName();
        }

        this.buttonList.clear();
        this.buttonList.add(
            this.saveButton = new GuiButton(
                0,
                this.width / 2 - 100,
                this.height / 4 + 96 + 12,
                I18n.format("selectWorld.renameButton")));
        this.buttonList
            .add(new GuiButton(1, this.width / 2 - 100, this.height / 4 + 120 + 12, I18n.format("gui.cancel")));

        this.nameField = new GuiTextField(this.fontRendererObj, this.width / 2 - 100, 60, 200, 20);
        this.nameField.setFocused(true);
        this.nameField.setMaxStringLength(64);
        this.nameField.setText(current);
        this.nameField.setCursorPositionEnd();
        this.saveButton.enabled = !this.nameField.getText()
            .trim()
            .isEmpty();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    private void save() {
        String newName = this.nameField.getText()
            .trim();
        if (!newName.isEmpty()) {
            this.mc.getSaveLoader()
                .renameWorld(this.folder, newName);
        }
        this.mc.displayGuiScreen(this.parentScreen);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) {
            return;
        }
        if (button.id == 0) {
            save();
        } else if (button.id == 1) {
            this.mc.displayGuiScreen(this.parentScreen);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(this.parentScreen);
            return;
        }
        this.nameField.textboxKeyTyped(typedChar, keyCode);
        this.saveButton.enabled = !this.nameField.getText()
            .trim()
            .isEmpty();
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            save();
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        this.nameField.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void updateScreen() {
        this.nameField.updateCursorCounter();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        this.drawCenteredString(
            this.fontRendererObj,
            I18n.format("selectWorld.renameTitle"),
            this.width / 2,
            20,
            0xFFFFFF);
        this.drawString(this.fontRendererObj, I18n.format("selectWorld.enterName"), this.width / 2 - 100, 47, 0xA0A0A0);
        this.nameField.drawTextBox();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
