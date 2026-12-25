package radar;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.monster.IMob;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.gen.Heightmap;
import org.dimdev.rift.listener.client.KeyBindingAdder;
import org.dimdev.rift.listener.client.OverlayRenderer;

public class Radar implements OverlayRenderer, KeyBindingAdder {
    static final int HALF = 40, STEP = 2;
    static final KeyBinding MAP = new KeyBinding("Mapa swiata", 77, "key.categories.misc");       // M
    static final KeyBinding POINT = new KeyBinding("Dodaj waypoint", 66, "key.categories.misc");  // B
    static final Map<Long, Integer> colors = new HashMap<>();
    static final List<Point> points = new ArrayList<>();
    static class Point {
        final int x, z;
        final String name;
        Point(int x, int z, String name) { this.x = x; this.z = z; this.name = name; }
    }
    private static Object world;
    private static File file;
    private boolean showMobs, tabWasDown;
    private int frame;

    @Override
    public Collection<? extends KeyBinding> getKeyBindings() {
        return Arrays.asList(MAP, POINT);
    }

    static long key(int x, int z) {
        return ((long) Math.floorDiv(x, STEP) << 32) | (Math.floorDiv(z, STEP) & 0xffffffffL);
    }

    private static void load(Minecraft mc) {
        world = mc.world;
        colors.clear();
        points.clear();
        String name = mc.getIntegratedServer() != null ? mc.getIntegratedServer().getFolderName() : "multi";
        name = name.replaceAll("[^A-Za-z0-9_-]", "_") + "_" + mc.world.dimension.getType().getId();
        file = new File(mc.gameDir, "waypoints_" + name + ".txt");
        try {
            if (file.exists()) for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String[] p = line.split(",", 3);
                points.add(new Point(Integer.parseInt(p[0]), Integer.parseInt(p[1]), p.length > 2 ? p[2] : ""));
            }
        } catch (Exception e) { e.printStackTrace(); }
    }

    static void save() {
        List<String> lines = new ArrayList<>();
        for (Point p : points) lines.add(p.x + "," + p.z + "," + p.name);
        try { Files.write(file.toPath(), lines, StandardCharsets.UTF_8); }
        catch (Exception e) { e.printStackTrace(); }
    }

    private void scan(Minecraft mc, int px, int pz) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = px - 64; x <= px + 64; x += STEP) {
            for (int z = pz - 64; z <= pz + 64; z += STEP) {
                pos.setPos(x, 64, z);
                if (!mc.world.isBlockLoaded(pos)) continue;
                pos.setPos(x, mc.world.getHeight(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z);
                IBlockState state = mc.world.getBlockState(pos);
                colors.put(key(x, z), 0xFF000000 | state.getMapColor(mc.world, pos).colorValue);
            }
        }
    }

    @Override
    public void renderOverlay() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.world == null) return;
        if (world != mc.world) load(mc);
        int px = (int) Math.floor(mc.player.posX), pz = (int) Math.floor(mc.player.posZ);
        if (frame++ % 20 == 0) scan(mc, px, pz);

        boolean tabDown = mc.gameSettings.keyBindPlayerList.isKeyDown();
        if (tabDown && !tabWasDown) showMobs = !showMobs;
        tabWasDown = tabDown;
        if (POINT.isPressed() && mc.currentScreen == null) { mc.displayGuiScreen(new NameScreen(px, pz)); return; }
        if (MAP.isPressed()) { mc.displayGuiScreen(new MapScreen()); return; }
        if (mc.currentScreen != null) return;

        int cx = mc.mainWindow.getScaledWidth() - HALF - 8, cy = HALF + 8;
        panel(cx - HALF, cy - HALF, cx + HALF, cy + HALF);
        Gui.drawRect(cx - HALF, cy - HALF, cx + HALF, cy + HALF, 0xFFD6C49A);
        // north is up, 1 pixel = 1 block
        for (int x = -HALF; x < HALF; x += STEP) {
            for (int y = -HALF; y < HALF; y += STEP) {
                Integer c = colors.get(key(px + x, pz + y));
                if (c != null) Gui.drawRect(cx + x, cy + y, cx + x + STEP, cy + y + STEP, c);
            }
        }
        for (Point p : points) dot(cx + clamp(p.x - px), cy + clamp(p.z - pz), 0xFF00FFFF);
        if (showMobs) for (Entity e : mc.world.loadedEntityList) {
            if (!(e instanceof EntityLiving)) continue;
            int x = (int) (e.posX - mc.player.posX), y = (int) (e.posZ - mc.player.posZ);
            if (Math.abs(x) < HALF && Math.abs(y) < HALF) dot(cx + x, cy + y, e instanceof IMob ? 0xFFFF0000 : 0xFF00FF00);
        }
        // player and view direction
        double yaw = Math.toRadians(mc.player.rotationYaw);
        dot(cx, cy, 0xFFFFFFFF);
        dot(cx - (int) Math.round(Math.sin(yaw) * 4), cy + (int) Math.round(Math.cos(yaw) * 4), 0xFFFFFF00);
        mc.fontRenderer.drawStringWithShadow("N", cx - 3, cy - HALF + 1, 0xFFFFFF);
        String where = px + ", " + (int) mc.player.posY + ", " + pz;
        mc.fontRenderer.drawStringWithShadow(where, cx - mc.fontRenderer.getStringWidth(where) / 2, cy + HALF + 6, 0xFFFFFF);
    }

    // raised grey panel, like the vanilla inventory
    static void panel(int x1, int y1, int x2, int y2) {
        Gui.drawRect(x1 - 4, y1 - 4, x2 + 4, y2 + 4, 0xFF000000);
        Gui.drawRect(x1 - 3, y1 - 3, x2 + 3, y2 + 3, 0xFFFFFFFF);
        Gui.drawRect(x1 - 1, y1 - 1, x2 + 3, y2 + 3, 0xFF555555);
        Gui.drawRect(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xFFC6C6C6);
    }

    static int clamp(int v) { return Math.max(-HALF + 1, Math.min(HALF - 1, v)); }

    static void dot(int x, int y, int color) { Gui.drawRect(x - 1, y - 1, x + 1, y + 1, color); }

    static class MapScreen extends GuiScreen {
        @Override
        public void render(int mouseX, int mouseY, float partialTicks) {
            drawDefaultBackground();
            if (mc.player == null) return;
            int cx = width / 2, cy = height / 2;
            int px = (int) Math.floor(mc.player.posX), pz = (int) Math.floor(mc.player.posZ);
            // 1 pixel = 2 blocks
            panel(16, 20, width - 16, height - 16);
            Gui.drawRect(16, 20, width - 16, height - 16, 0xFFD6C49A);
            for (Map.Entry<Long, Integer> e : colors.entrySet()) {
                int x = (int) (e.getKey() >> 32) * STEP, z = (int) e.getKey().longValue() * STEP;
                int sx = cx + (x - px) / STEP, sy = cy + (z - pz) / STEP;
                if (sx >= 16 && sy >= 20 && sx < width - 16 && sy < height - 16) Gui.drawRect(sx, sy, sx + 1, sy + 1, e.getValue());
            }
            for (Point p : points) {
                int sx = cx + (p.x - px) / STEP, sy = cy + (p.z - pz) / STEP;
                dot(sx, sy, 0xFF00FFFF);
                drawString(fontRenderer, (p.name.isEmpty() ? p.x + ", " + p.z : p.name), sx + 3, sy - 4, 0x00FFFF);
            }
            dot(cx, cy, 0xFFFFFFFF);
            drawString(fontRenderer, "LPM: dodaj waypoint, PPM: usun, Esc: zamknij", 5, 5, 0xFFFFFF);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int x = (int) Math.floor(mc.player.posX) + ((int) mouseX - width / 2) * STEP;
            int z = (int) Math.floor(mc.player.posZ) + ((int) mouseY - height / 2) * STEP;
            if (button == 0) mc.displayGuiScreen(new NameScreen(x, z));
            if (button == 1) {
                points.removeIf(p -> Math.abs(p.x - x) < 8 && Math.abs(p.z - z) < 8);
                save();
            }
            return true;
        }
    }

    static class NameScreen extends GuiScreen {
        private final int x, z;
        private GuiTextField field;

        NameScreen(int x, int z) { this.x = x; this.z = z; }

        @Override
        protected void initGui() {
            field = new GuiTextField(0, fontRenderer, width / 2 - 100, height / 2 - 10, 200, 20);
            field.setMaxStringLength(32);
            field.setFocused(true);
        }

        @Override
        public void render(int mouseX, int mouseY, float partialTicks) {
            drawDefaultBackground();
            panel(width / 2 - 125, height / 2 - 30, width / 2 + 125, height / 2 + 16);
            Gui.drawRect(width / 2 - 125, height / 2 - 30, width / 2 + 125, height / 2 - 14, 0xFF555555);
            drawString(fontRenderer, "Nazwa waypointa (Enter: zapisz, Esc: anuluj)", width / 2 - 100, height / 2 - 24, 0xFFFFFF);
            field.drawTextField(mouseX, mouseY, partialTicks);
        }

        @Override
        public boolean charTyped(char c, int modifiers) { return field.charTyped(c, modifiers); }

        @Override
        public boolean keyPressed(int key, int scanCode, int modifiers) {
            if (key == 257 || key == 335) { // Enter
                points.add(new Point(x, z, field.getText().trim()));
                save();
                mc.displayGuiScreen(null);
                return true;
            }
            if (key == 256) { mc.displayGuiScreen(null); return true; } // Esc
            return field.keyPressed(key, scanCode, modifiers);
        }
    }
}
