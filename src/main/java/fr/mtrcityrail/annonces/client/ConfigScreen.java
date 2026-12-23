package fr.mtrcityrail.annonces.client;

import fr.mtrcityrail.annonces.Ids;
import fr.mtrcityrail.annonces.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ConfigScreen extends Screen {
    private final Net.Open data;
    private EditBox url, range;
    private String error = "";

    private ConfigScreen(Net.Open data) {
        super(Component.literal("Haut-parleur MTR CityRail"));
        this.data = data;
    }

    public static void open(Net.Open data) { Minecraft.getInstance().setScreen(new ConfigScreen(data)); }

    @Override protected void init() {
        int w = Math.min(360, width - 20), x = (width - w) / 2, y = height / 2 - 60;
        String oldUrl = url == null ? data.url() : url.getValue();
        String oldRange = range == null ? "" + data.range() : range.getValue();
        url = new EditBox(font, x, y + 14, w, 20, Component.literal("URL"));
        url.setMaxLength(250);
        url.setValue(oldUrl);
        range = new EditBox(font, x, y + 56, 60, 20, Component.literal("Rayon"));
        range.setMaxLength(3);
        range.setValue(oldRange);
        addRenderableWidget(url);
        addRenderableWidget(range);
        addRenderableWidget(Button.builder(Component.literal("Enregistrer"), b -> save()).bounds(x, y + 100, w / 2 - 4, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Annuler"), b -> onClose()).bounds(x + w / 2 + 4, y + 100, w / 2 - 4, 20).build());
        setInitialFocus(url);
    }

    private void save() {
        if (Ids.stationId(url.getValue()) == null) { error = "Adresse invalide (…/MTRCityRail/Station/Ligne)"; return; }
        int r;
        try { r = Integer.parseInt(range.getValue().trim()); } catch (NumberFormatException e) { r = 0; }
        if (r < 1 || r > 500) { error = "Rayon : un nombre de 1 à 500"; return; }
        Net.toServer(new Net.Save(data.pos(), url.getValue().trim(), r));
        onClose();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int w = Math.min(360, width - 20), x = (width - w) / 2, y = height / 2 - 60;
        g.drawCenteredString(font, title, width / 2, y - 16, 0xFFFFFF);
        g.drawString(font, "Adresse de la station (Ctrl+V)", x, y + 2, 0xA0A0A0);
        g.drawString(font, "Rayon d'écoute (blocs)", x, y + 44, 0xA0A0A0);
        g.drawCenteredString(font, error, width / 2, y + 86, 0xFF5555);
        super.render(g, mx, my, pt);
    }

    @Override public boolean isPauseScreen() { return false; }
}
