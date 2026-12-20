package com.example.winpc.client;

import com.example.winpc.WinPcNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Рабочий стол Windows 7: загрузка, иконки, окна, меню «Пуск», файлы. */
public class DesktopScreen extends Screen {
    private static final long BOOT_MS = 3500;
    private static final int TASKBAR = 24;
    private static final int MENU_X = 2;
    private static final int MENU_W = 154;
    private static final int ICON_X = 34;
    private static final int MAX_FILES = 64;
    private static final int MAX_LEN = 4000;
    private static final String[] APPS = {"Компьютер", "Блокнот", "Командная строка"};
    private static final String[] ICON_LABELS = {"Компьютер", "Блокнот", "cmd", "Корзина"};
    private static final int[] ICON_COLORS = {0xFF4A90D9, 0xFFF2EFA0, 0xFF202020, 0xFFB8C4D0};

    private final BlockPos unitPos;
    private final Map<String, String> cFiles = new TreeMap<>();
    private final Map<String, String> eFiles = new TreeMap<>();
    private final boolean hasE;

    private final long openTime = System.currentTimeMillis();
    private final List<Win> windows = new ArrayList<>();
    private boolean startOpen = false;
    private Win dragging;
    private int dragDX, dragDY;
    private int lastIcon = -1;
    private long lastIconTime = 0;

    private record Entry(String name, boolean dir, String path) { }

    public DesktopScreen(BlockPos unitPos, NbtCompound data) {
        super(Text.literal("Windows 7"));
        this.unitPos = unitPos;
        NbtCompound d = data == null ? new NbtCompound() : data;
        readDrive(d.getCompound("c"), cFiles);
        readDrive(d.getCompound("e"), eFiles);
        this.hasE = d.getBoolean("hasE");
    }

    private static void readDrive(NbtCompound n, Map<String, String> m) {
        for (String k : n.getKeys()) {
            m.put(k, n.getString(k));
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private boolean booting() {
        return System.currentTimeMillis() - openTime < BOOT_MS;
    }

    // ------------------------------------------------------------ файлы

    private Map<String, String> files(char d) {
        return d == 'E' ? eFiles : cFiles;
    }

    private void sendOp(String op, char drive, String path, String content) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(unitPos);
        buf.writeString(op);
        buf.writeByte(drive);
        buf.writeString(path);
        buf.writeString(content);
        ClientPlayNetworking.send(WinPcNetworking.DISK_OP, buf);
    }

    /** Сохраняет файл; false, если диск полон. */
    private boolean saveFile(char d, String path, String content) {
        Map<String, String> m = files(d);
        if (!m.containsKey(path) && m.size() >= MAX_FILES) {
            return false;
        }
        String text = content.length() > MAX_LEN ? content.substring(0, MAX_LEN) : content;
        m.put(path, text);
        sendOp("save", d, path, text);
        return true;
    }

    private boolean makeDir(char d, String path) {
        Map<String, String> m = files(d);
        if (!m.containsKey(path) && m.size() >= MAX_FILES) {
            return false;
        }
        m.put(path, "");
        sendOp("mkdir", d, path, "");
        return true;
    }

    private void deletePath(char d, String path) {
        Map<String, String> m = files(d);
        m.remove(path);
        if (path.endsWith("/")) {
            m.keySet().removeIf(k -> k.startsWith(path));
        }
        sendOp("delete", d, path, "");
    }

    private List<Entry> listDir(char d, String dir) {
        Map<String, String> m = files(d);
        Set<String> folders = new TreeSet<>();
        List<Entry> fl = new ArrayList<>();
        for (String k : m.keySet()) {
            if (!k.startsWith(dir)) {
                continue;
            }
            String rest = k.substring(dir.length());
            if (rest.isEmpty()) {
                continue;
            }
            int i = rest.indexOf('/');
            if (i < 0) {
                fl.add(new Entry(rest, false, k));
            } else {
                folders.add(rest.substring(0, i));
            }
        }
        List<Entry> out = new ArrayList<>();
        for (String f : folders) {
            out.add(new Entry(f, true, dir + f + "/"));
        }
        out.addAll(fl);
        return out;
    }

    private static String titleFor(String path) {
        String name = path == null ? "Безымянный" : path.substring(path.lastIndexOf('/') + 1);
        return name + " — Блокнот";
    }

    private void button(DrawContext ctx, int x, int y, int w, String label) {
        ctx.fill(x, y, x + w, y + 14, 0xFFDDE6F0);
        ctx.drawBorder(x, y, w, 14, 0xFF7F9DB8);
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 3, 0xFF000000, false);
    }

    // ------------------------------------------------------------ рисование

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long t = System.currentTimeMillis() - openTime;
        if (t < BOOT_MS) {
            renderBoot(ctx, t);
            return;
        }
        renderDesktop(ctx, mouseX, mouseY);
    }

    private void renderBoot(DrawContext ctx, long t) {
        ctx.fill(0, 0, width, height, 0xFF000000);
        int cx = width / 2;
        int cy = height / 2 - 20;
        ctx.fill(cx - 15, cy - 15, cx - 1, cy - 1, 0xFFE8452C);
        ctx.fill(cx + 1, cy - 15, cx + 15, cy - 1, 0xFF7CC242);
        ctx.fill(cx - 15, cy + 1, cx - 1, cy + 15, 0xFF1F8DE0);
        ctx.fill(cx + 1, cy + 1, cx + 15, cy + 15, 0xFFF9C800);
        String s = "Запуск Windows";
        ctx.drawText(textRenderer, s, cx - textRenderer.getWidth(s) / 2, cy + 26, 0xFFFFFFFF, false);
        int bw = 110;
        int bx = cx - bw / 2;
        int by = cy + 42;
        ctx.drawBorder(bx, by, bw, 6, 0xFF707070);
        int head = (int) ((t / 15) % (bw + 30));
        int from = Math.max(0, head - 30);
        int to = Math.min(bw - 2, head);
        if (to > from) {
            ctx.fill(bx + 1 + from, by + 1, bx + 1 + to, by + 5, 0xFF4CD964);
        }
    }

    private void renderDesktop(DrawContext ctx, int mx, int my) {
        int tb = height - TASKBAR;
        ctx.fillGradient(0, 0, width, tb, 0xFF1B5FA8, 0xFF8FD3FF);

        for (int i = 0; i < ICON_LABELS.length; i++) {
            int ix = ICON_X;
            int iy = 12 + i * 54;
            ctx.fill(ix, iy, ix + 32, iy + 32, ICON_COLORS[i]);
            ctx.drawBorder(ix, iy, 32, 32, 0xFFFFFFFF);
            String label = ICON_LABELS[i];
            ctx.drawText(textRenderer, label, ix + 16 - textRenderer.getWidth(label) / 2, iy + 36, 0xFFFFFFFF, true);
        }

        for (int i = 0; i < windows.size(); i++) {
            windows.get(i).draw(ctx, i == windows.size() - 1);
        }

        ctx.fillGradient(0, tb, width, height, 0xFF3A5A85, 0xFF16263F);
        ctx.fill(2, tb + 2, 52, height - 2, startOpen ? 0xFF2E8B57 : 0xFF3CA55C);
        ctx.fill(6, tb + 7, 10, tb + 11, 0xFFE8452C);
        ctx.fill(11, tb + 7, 15, tb + 11, 0xFF7CC242);
        ctx.fill(6, tb + 12, 10, tb + 16, 0xFF1F8DE0);
        ctx.fill(11, tb + 12, 15, tb + 16, 0xFFF9C800);
        ctx.drawText(textRenderer, "Пуск", 19, tb + 8, 0xFFFFFFFF, false);

        int bx = 58;
        for (int i = 0; i < windows.size(); i++) {
            Win w = windows.get(i);
            ctx.fill(bx, tb + 3, bx + 84, height - 3, i == windows.size() - 1 ? 0xFF5B86B8 : 0xFF3F628F);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(w.title, 76), bx + 4, tb + 8, 0xFFFFFFFF, false);
            bx += 88;
        }

        String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        ctx.drawText(textRenderer, clock, width - textRenderer.getWidth(clock) - 6, tb + 8, 0xFFFFFFFF, false);

        if (startOpen) {
            int menuH = (APPS.length + 1) * 22 + 8;
            int menuY = tb - menuH;
            ctx.fill(MENU_X, menuY, MENU_X + MENU_W, tb, 0xFFE6EEF7);
            ctx.drawBorder(MENU_X, menuY, MENU_W, menuH, 0xFF3A5A85);
            for (int i = 0; i <= APPS.length; i++) {
                int ry = menuY + 4 + i * 22;
                boolean hover = mx >= MENU_X && mx < MENU_X + MENU_W && my >= ry && my < ry + 22;
                if (hover) {
                    ctx.fill(MENU_X + 2, ry, MENU_X + MENU_W - 2, ry + 22, 0xFFBBD6F2);
                }
                String name = i < APPS.length ? APPS[i] : "Завершение работы";
                ctx.drawText(textRenderer, name, MENU_X + 10, ry + 7, i < APPS.length ? 0xFF000000 : 0xFF8B1A1A, false);
            }
        }
    }

    // ------------------------------------------------------------ мышь

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (booting()) {
            return true;
        }
        int x = (int) mouseX;
        int y = (int) mouseY;
        int tb = height - TASKBAR;

        if (startOpen) {
            int menuH = (APPS.length + 1) * 22 + 8;
            int menuY = tb - menuH;
            if (x >= MENU_X && x < MENU_X + MENU_W && y >= menuY && y < tb) {
                int rel = y - menuY - 4;
                if (rel >= 0) {
                    int idx = rel / 22;
                    if (idx < APPS.length) {
                        openApp(idx);
                    } else if (idx == APPS.length) {
                        close();
                        return true;
                    }
                }
                startOpen = false;
                return true;
            }
            if (!(x >= 2 && x < 52 && y >= tb)) {
                startOpen = false;
            }
        }

        if (y >= tb) {
            if (x >= 2 && x < 52) {
                startOpen = !startOpen;
                return true;
            }
            int bx = 58;
            for (Win w : new ArrayList<>(windows)) {
                if (x >= bx && x < bx + 84) {
                    windows.remove(w);
                    windows.add(w);
                }
                bx += 88;
            }
            return true;
        }

        for (int i = windows.size() - 1; i >= 0; i--) {
            Win w = windows.get(i);
            if (x >= w.wx && x < w.wx + w.ww && y >= w.wy && y < w.wy + w.wh) {
                windows.remove(i);
                windows.add(w);
                if (y < w.wy + 20) {
                    if (x >= w.wx + w.ww - 20) {
                        windows.remove(w);
                    } else {
                        dragging = w;
                        dragDX = x - w.wx;
                        dragDY = y - w.wy;
                    }
                } else {
                    w.click(x, y);
                }
                return true;
            }
        }

        for (int i = 0; i < ICON_LABELS.length; i++) {
            int iy = 12 + i * 54;
            if (x >= ICON_X - 12 && x < ICON_X + 44 && y >= iy && y < iy + 50) {
                long now = System.currentTimeMillis();
                if (lastIcon == i && now - lastIconTime < 500) {
                    openApp(i);
                    lastIcon = -1;
                } else {
                    lastIcon = i;
                    lastIconTime = now;
                }
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (dragging != null) {
            dragging.wx = Math.max(0, Math.min(width - dragging.ww, (int) mouseX - dragDX));
            dragging.wy = Math.max(0, Math.min(height - TASKBAR - 20, (int) mouseY - dragDY));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = null;
        return true;
    }

    // ------------------------------------------------------------ клавиатура

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (!booting() && !windows.isEmpty()) {
            windows.get(windows.size() - 1).charTyped(chr);
            return true;
        }
        return super.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!booting() && !windows.isEmpty() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            windows.get(windows.size() - 1).key(keyCode);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ------------------------------------------------------------ программы

    private void openApp(int index) {
        switch (index) {
            case 0 -> windows.add(new Explorer());
            case 1 -> windows.add(new Notepad(' ', null, ""));
            case 2 -> windows.add(new Cmd());
            default -> { }
        }
    }

    private abstract class Win {
        String title;
        int wx, wy, ww, wh;

        Win(String title, int w, int h) {
            this.title = title;
            this.ww = w;
            this.wh = h;
            int n = windows.size();
            this.wx = Math.max(0, Math.min(90 + n * 22, width - w));
            this.wy = Math.max(0, Math.min(20 + n * 22, height - TASKBAR - h));
        }

        void draw(DrawContext ctx, boolean active) {
            ctx.fill(wx - 1, wy - 1, wx + ww + 1, wy + wh + 1, 0xFF1A3A5C);
            ctx.fillGradient(wx, wy, wx + ww, wy + 20,
                    active ? 0xFF6FA8DC : 0xFF9DB8D2, active ? 0xFF3B78B8 : 0xFF7F9DB8);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(title, ww - 30), wx + 6, wy + 6, 0xFFFFFFFF, true);
            ctx.fill(wx + ww - 20, wy + 3, wx + ww - 4, wy + 17, 0xFFC94A3A);
            ctx.drawText(textRenderer, "x", wx + ww - 14, wy + 5, 0xFFFFFFFF, false);
            ctx.fill(wx, wy + 20, wx + ww, wy + wh, 0xFFF0F0F0);
            renderBody(ctx, wx + 2, wy + 22, ww - 4, wh - 24);
        }

        abstract void renderBody(DrawContext ctx, int bx, int by, int bw, int bh);

        void click(int mx, int my) { }

        void charTyped(char c) { }

        void key(int code) { }
    }

    private class Notepad extends Win {
        private final StringBuilder text = new StringBuilder();
        private char drive;
        private String path;
        private long savedAt = 0;
        private String note = "";

        Notepad(char drive, String path, String content) {
            super(titleFor(path), 300, 210);
            this.drive = drive;
            this.path = path;
            this.text.append(content);
        }

        private void save() {
            if (path == null) {
                int n = 1;
                String p;
                do {
                    p = "Документы/Заметка " + n + ".txt";
                    n++;
                } while (cFiles.containsKey(p));
                drive = 'C';
                path = p;
            }
            if (saveFile(drive, path, text.toString())) {
                title = titleFor(path);
                note = "Сохранено";
            } else {
                note = "Диск полон";
            }
            savedAt = System.currentTimeMillis();
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + 16, 0xFFE4ECF5);
            button(ctx, bx + 2, by + 1, 70, "Сохранить");
            if (System.currentTimeMillis() - savedAt < 2000) {
                ctx.drawText(textRenderer, note, bx + 80, by + 4, 0xFF1E7A34, false);
            } else if (path != null) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(drive + ":/" + path, bw - 84),
                        bx + 80, by + 4, 0xFF606060, false);
            }
            int ty = by + 16;
            ctx.fill(bx, ty, bx + bw, by + bh, 0xFFFFFFFF);
            String content = text.toString() + (((System.currentTimeMillis() / 500) % 2 == 0) ? "_" : "");
            String[] lines = content.split("\n", -1);
            int max = Math.max(1, (bh - 20) / 10);
            int start = Math.max(0, lines.length - max);
            for (int i = start; i < lines.length; i++) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(lines[i], bw - 6),
                        bx + 3, ty + 3 + (i - start) * 10, 0xFF000000, false);
            }
        }

        @Override
        void click(int mx, int my) {
            int bx = wx + 2;
            int by = wy + 22;
            if (my >= by && my < by + 16 && mx >= bx + 2 && mx < bx + 72) {
                save();
            }
        }

        @Override
        void charTyped(char c) {
            if (c >= 32 && c != 127 && text.length() < MAX_LEN) {
                text.append(c);
            }
        }

        @Override
        void key(int code) {
            if ((code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) && text.length() < MAX_LEN) {
                text.append('\n');
            } else if (code == GLFW.GLFW_KEY_BACKSPACE && text.length() > 0) {
                text.deleteCharAt(text.length() - 1);
            }
        }
    }

    private class Cmd extends Win {
        private static final String PROMPT = "C:\\Users\\Steve>";
        private final List<String> lines = new ArrayList<>();
        private final StringBuilder input = new StringBuilder();

        Cmd() {
            super("Командная строка", 340, 200);
            lines.add("Microsoft Windows [Version 6.1.7601]");
            lines.add("Copyright (c) 2009 Microsoft Corporation.");
            lines.add("Введите help, чтобы увидеть список команд.");
            lines.add("");
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFF000000);
            List<String> all = new ArrayList<>(lines);
            all.add(PROMPT + input + (((System.currentTimeMillis() / 500) % 2 == 0) ? "_" : ""));
            int max = Math.max(1, (bh - 4) / 10);
            int start = Math.max(0, all.size() - max);
            for (int i = start; i < all.size(); i++) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(all.get(i), bw - 6),
                        bx + 3, by + 3 + (i - start) * 10, 0xFFC0C0C0, false);
            }
        }

        @Override
        void charTyped(char c) {
            if (c >= 32 && c != 127 && input.length() < 120) {
                input.append(c);
            }
        }

        @Override
        void key(int code) {
            if (code == GLFW.GLFW_KEY_BACKSPACE && input.length() > 0) {
                input.deleteCharAt(input.length() - 1);
            } else if (code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) {
                String cmd = input.toString();
                lines.add(PROMPT + cmd);
                input.setLength(0);
                run(cmd.trim());
            }
        }

        private void run(String c) {
            if (c.isEmpty()) {
                return;
            }
            String low = c.toLowerCase();
            if (low.equals("help")) {
                lines.add("HELP, VER, CLS, DATE, TIME, DIR, TYPE <файл>, WHOAMI, ECHO, EXIT");
            } else if (low.equals("ver")) {
                lines.add("Microsoft Windows [Version 6.1.7601]");
            } else if (low.equals("cls")) {
                lines.clear();
            } else if (low.equals("date")) {
                lines.add("Текущая дата: " + LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy")));
            } else if (low.equals("time")) {
                lines.add("Текущее время: " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
            } else if (low.equals("dir")) {
                lines.add(" Содержимое папки C:\\");
                lines.add("");
                for (Entry e : listDir('C', "")) {
                    lines.add((e.dir() ? "<DIR>  " : "       ") + e.name());
                }
            } else if (low.startsWith("type ")) {
                String v = cFiles.get(c.substring(5).trim());
                if (v == null) {
                    lines.add("Не удаётся найти указанный файл.");
                } else {
                    for (String s : v.split("\n")) {
                        lines.add(s);
                    }
                }
            } else if (low.equals("whoami")) {
                lines.add("pc\\steve");
            } else if (low.equals("echo")) {
                lines.add("");
            } else if (low.startsWith("echo ")) {
                lines.add(c.substring(5));
            } else if (low.equals("exit")) {
                windows.remove(this);
            } else {
                String first = c.split("\\s+")[0];
                lines.add("\"" + first + "\" не является внутренней или внешней командой,");
                lines.add("исполняемой программой или пакетным файлом.");
            }
        }
    }

    private class Explorer extends Win {
        private char drive = ' ';
        private String dir = "";
        private String selected = null;
        private long lastClick = 0;
        private String status = "";
        private long statusAt = 0;

        Explorer() {
            super("Компьютер", 340, 200);
        }

        private List<Entry> entries() {
            if (drive == ' ') {
                List<Entry> out = new ArrayList<>();
                out.add(new Entry("Локальный диск (C:)", true, "C"));
                out.add(new Entry(hasE ? "Съёмный диск (E:) — флешка" : "Съёмный диск (E:) — нет флешки", true, "E"));
                return out;
            }
            return listDir(drive, dir);
        }

        private void say(String s) {
            status = s;
            statusAt = System.currentTimeMillis();
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFFFFFFFF);
            ctx.fill(bx, by, bx + bw, by + 16, 0xFFE4ECF5);
            button(ctx, bx + 2, by + 1, 50, "Назад");
            button(ctx, bx + 54, by + 1, 60, "Папка+");
            button(ctx, bx + 116, by + 1, 50, "Удалить");
            button(ctx, bx + 168, by + 1, 70, drive == 'E' ? "На C:" : "На E:");

            String addr = drive == ' ' ? "Компьютер" : drive + ":/" + dir;
            ctx.drawText(textRenderer, textRenderer.trimToWidth(addr, bw - 8), bx + 4, by + 20, 0xFF404040, false);
            if (System.currentTimeMillis() - statusAt < 2500) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(status, bw - 8), bx + 4, by + bh - 11, 0xFF1E7A34, false);
            }

            List<Entry> es = entries();
            int rows = Math.max(1, (bh - 50) / 12);
            for (int i = 0; i < es.size() && i < rows; i++) {
                Entry e = es.get(i);
                int ry = by + 34 + i * 12;
                if (e.path().equals(selected)) {
                    ctx.fill(bx + 2, ry - 1, bx + bw - 2, ry + 11, 0xFFBBD6F2);
                }
                String label = (e.dir() ? "[Папка] " : "") + e.name();
                ctx.drawText(textRenderer, textRenderer.trimToWidth(label, bw - 10), bx + 6, ry + 1, 0xFF000000, false);
            }
        }

        @Override
        void click(int mx, int my) {
            int bx = wx + 2;
            int by = wy + 22;
            if (my >= by && my < by + 16) {
                if (mx >= bx + 2 && mx < bx + 52) {
                    back();
                } else if (mx >= bx + 54 && mx < bx + 114) {
                    newFolder();
                } else if (mx >= bx + 116 && mx < bx + 166) {
                    deleteSelected();
                } else if (mx >= bx + 168 && mx < bx + 238) {
                    copySelected();
                }
                return;
            }
            if (my < by + 33) {
                return;
            }
            int row = (my - (by + 33)) / 12;
            List<Entry> es = entries();
            if (row < 0 || row >= es.size()) {
                return;
            }
            Entry e = es.get(row);
            long now = System.currentTimeMillis();
            boolean dbl = e.path().equals(selected) && now - lastClick < 500;
            lastClick = now;
            selected = e.path();
            if (dbl) {
                open(e);
            }
        }

        private void open(Entry e) {
            if (drive == ' ') {
                if (e.path().equals("E") && !hasE) {
                    say("Флешка не вставлена");
                    return;
                }
                drive = e.path().charAt(0);
                dir = "";
                selected = null;
            } else if (e.dir()) {
                dir = e.path();
                selected = null;
            } else {
                windows.add(new Notepad(drive, e.path(), files(drive).getOrDefault(e.path(), "")));
            }
        }

        private void back() {
            if (!dir.isEmpty()) {
                dir = dir.substring(0, dir.lastIndexOf('/', dir.length() - 2) + 1);
            } else if (drive != ' ') {
                drive = ' ';
            }
            selected = null;
        }

        private void newFolder() {
            if (drive == ' ') {
                return;
            }
            int n = 1;
            String p;
            do {
                p = dir + "Новая папка" + (n == 1 ? "" : " " + n) + "/";
                n++;
            } while (files(drive).containsKey(p));
            if (!makeDir(drive, p)) {
                say("Диск полон");
            }
        }

        private void deleteSelected() {
            if (drive == ' ' || selected == null) {
                return;
            }
            deletePath(drive, selected);
            selected = null;
        }

        private void copySelected() {
            if (drive == ' ' || selected == null || selected.endsWith("/")) {
                say("Выберите файл");
                return;
            }
            char target = drive == 'C' ? 'E' : 'C';
            if (target == 'E' && !hasE) {
                say("Флешка не вставлена");
                return;
            }
            String name = selected.substring(selected.lastIndexOf('/') + 1);
            String targetPath = (target == 'C' ? "Загрузки/" : "") + name;
            if (saveFile(target, targetPath, files(drive).getOrDefault(selected, ""))) {
                say("Скопировано на " + target + ":");
            } else {
                say("Диск полон");
            }
        }
    }
}
