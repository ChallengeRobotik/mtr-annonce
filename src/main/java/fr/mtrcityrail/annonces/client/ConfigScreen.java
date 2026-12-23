package fr.mtrcityrail.annonces.client;

import fr.mtrcityrail.annonces.Ids;
import fr.mtrcityrail.annonces.Net;
import fr.mtrcityrail.annonces.Size;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ConfigScreen extends Screen {
    private static final String[] AXES = {"X (est / ouest)", "Y (haut / bas)", "Z (nord / sud)"};
    private final Net.Open data;
    private final String[] values;
    private String urlValue;
    private boolean show;
    private EditBox url;
    private final EditBox[] size = new EditBox[3];
    private String error = "";
    private int left, top, w;

    private ConfigScreen(Net.Open data) {
        super(Component.literal("Haut-parleur MTR CityRail"));
        this.data = data;
        this.urlValue = data.url();
        this.values = new String[]{"" + data.size().x(), "" + data.size().y(), "" + data.size().z()};
        this.show = true;   // la zone est affichée dès l'ouverture
    }

    public static void open(Net.Open data) { Minecraft.getInstance().setScreen(new ConfigScreen(data)); }

    @Override protected void init() {
        // Panneau à gauche, pour laisser voir la zone à droite
        w = Math.min(230, width - 20);
        left = 10;
        top = Math.max(4, height / 2 - 110);

        url = new EditBox(font, left, top + 26, w, 18, Component.literal("URL"));
        url.setMaxLength(250);
        url.setValue(urlValue);
        url.setResponder(v -> urlValue = v);
        addRenderableWidget(url);

        for (int i = 0; i < 3; i++) {
            final int axis = i;
            int y = top + 62 + i * 22;
            addRenderableWidget(Button.builder(Component.literal("-"), b -> step(axis, -1)).bounds(left + 100, y, 20, 18).build());
            EditBox box = new EditBox(font, left + 124, y, 40, 18, Component.literal(AXES[i]));
            box.setMaxLength(3);
            box.setFilter(t -> t.matches("\\d*"));
            box.setValue(values[i]);
            box.setResponder(v -> { values[axis] = v; preview(); });
            size[i] = box;
            addRenderableWidget(box);
            addRenderableWidget(Button.builder(Component.literal("+"), b -> step(axis, 1)).bounds(left + 168, y, 20, 18).build());
        }

        addRenderableWidget(Button.builder(showLabel(), b -> {
            show = !show;
            b.setMessage(showLabel());
            preview();
        }).bounds(left, top + 142, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Enregistrer"), b -> save()).bounds(left, top + 178, w / 2 - 3, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Annuler"), b -> onClose()).bounds(left + w / 2 + 3, top + 178, w / 2 - 3, 20).build());
        preview();
    }

    private Component showLabel() { return Component.literal("Afficher la zone : " + (show ? "OUI" : "NON")); }

    private int number(int axis) {
        try { return Integer.parseInt(values[axis]); } catch (NumberFormatException e) { return 0; }
    }

    private Size current() { return new Size(number(0), number(1), number(2)); }

    private void step(int axis, int dir) {
        int v = number(axis) + dir * (hasShiftDown() ? 5 : 1);
        size[axis].setValue("" + Math.max(0, Math.min(Size.MAX, v)));
    }

    private void preview() {
        if (show) ZonePreview.show(data.pos(), current());
        else ZonePreview.hide(data.pos());
    }

    private void save() {
        if (Ids.stationId(urlValue) == null) { error = "Adresse de station invalide"; return; }
        for (String v : values)
            if (v.isEmpty() || Integer.parseInt(v) > Size.MAX) { error = "X, Y, Z : de 0 à " + Size.MAX; return; }
        Net.toServer(new Net.Save(data.pos(), urlValue.trim(), current()));
        preview();
        super.onClose();
    }

    /** Annuler ou Échap : le contour revient à la taille enregistrée. */
    @Override public void onClose() {
        if (show && !data.url().isEmpty()) ZonePreview.show(data.pos(), data.size());
        else ZonePreview.hide(data.pos());
        super.onClose();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(left - 6, top - 2, left + w + 6, top + 204, 0xB0000000);
        g.drawString(font, title, left, top + 3, 0xFFFFFF);
        g.drawString(font, "Adresse de la station (Ctrl+V)", left, top + 15, 0xA0A0A0);
        g.drawString(font, "Blocs de chaque côté (Maj = 5)", left, top + 50, 0xA0A0A0);
        for (int i = 0; i < 3; i++) g.drawString(font, AXES[i], left, top + 67 + i * 22, 0xFFFFFF);
        g.drawString(font, "Total : " + (number(0) * 2 + 1) + " × " + (number(1) * 2 + 1) + " × " + (number(2) * 2 + 1),
                left, top + 130, 0xA0A0A0);
        g.drawString(font, error, left, top + 166, 0xFF5555);
        super.render(g, mx, my, pt);
    }

    @Override public boolean isPauseScreen() { return false; }
}
