package com.example.winpc.client;

import com.example.winpc.WinPcNetworking;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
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
    private static final int ROW = 18;
    private static final int ICON_X = 34;
    private static final int MAX_FILES = 64;
    private static final int MAX_LEN = 4000;
    private static final String[] APPS = {"Компьютер", "Блокнот", "Командная строка", "Сапёр", "Косынка", "Браузер",
            "Сообщения", "Калькулятор", "Paint", "Плеер"};
    private static final String[] ICON_LABELS = {"Компьютер", "Блокнот", "cmd", "Сапёр", "Косынка", "Браузер",
            "Сообщения", "Калькулятор", "Paint", "Плеер", "Корзина"};
    private static final String[] ICON_TEX = {"computer", "notepad", "cmd", null, null, "browser",
            null, null, null, null, "recycle"};
    private static final String[] APP_ICON = {"computer", "notepad", "cmd", null, null, "browser",
            null, null, null, null};
    private static final int[] ICON_COLORS = {0xFF4A90D9, 0xFFF2EFA0, 0xFF202020, 0xFFB8C4D0,
            0xFF1E7A3C, 0xFF5DAE3C, 0xFF3B78B8, 0xFFD0D8E0, 0xFFE8A030, 0xFF8A4FC0, 0xFFB8C4D0};

    private final BlockPos unitPos;
    private final Map<String, String> cFiles = new TreeMap<>();
    private final Map<String, String> eFiles = new TreeMap<>();
    private boolean hasE;
    private boolean locked;
    private final StringBuilder pw = new StringBuilder();
    private String loginMsg = "";
    private long loginMsgAt = 0;
    private String address = "";
    private boolean antivirus = false;
    private long bsodAt = 0;
    private String notice = "";
    private long noticeUntil = 0;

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
        this.locked = d.getBoolean("locked");
        loadData(d);
        int stolen = d.getInt("stolen");
        if (stolen > 0) {
            this.notice = "Получены файлы (" + stolen + "): папка Украдено";
            this.noticeUntil = System.currentTimeMillis() + BOOT_MS + 8000;
        }
    }

    private void loadData(NbtCompound d) {
        cFiles.clear();
        eFiles.clear();
        readDrive(d.getCompound("c"), cFiles);
        readDrive(d.getCompound("e"), eFiles);
        hasE = d.getBoolean("hasE");
        address = d.getString("addr");
    }

    private void renderLogin(DrawContext ctx) {
        ctx.fillGradient(0, 0, width, height, 0xFF1B5FA8, 0xFF0B2A52);
        int cx = width / 2;
        int cy = height / 2 - 20;
        ctx.fill(cx - 20, cy - 36, cx + 20, cy + 4, 0xFFD0D8E0);
        ctx.drawBorder(cx - 20, cy - 36, 40, 40, 0xFFFFFFFF);
        ctx.fill(cx - 7, cy - 30, cx + 7, cy - 16, 0xFF4A6FA5);
        ctx.fill(cx - 12, cy - 14, cx + 12, cy + 2, 0xFF4A6FA5);
        ctx.drawText(textRenderer, "Steve", cx - textRenderer.getWidth("Steve") / 2, cy + 8, 0xFFFFFFFF, true);
        int fw = 120;
        ctx.fill(cx - fw / 2, cy + 22, cx + fw / 2, cy + 38, 0xFFFFFFFF);
        ctx.drawBorder(cx - fw / 2, cy + 22, fw, 16, 0xFF3B78B8);
        String stars = "*".repeat(pw.length()) + (((System.currentTimeMillis() / 500) % 2 == 0) ? "_" : "");
        ctx.drawText(textRenderer, textRenderer.trimToWidth(stars, fw - 8), cx - fw / 2 + 4, cy + 26, 0xFF000000, false);
        String hint = "Введите пароль и нажмите Enter";
        ctx.drawText(textRenderer, hint, cx - textRenderer.getWidth(hint) / 2, cy + 44, 0xFFC0D8F0, false);
        if (System.currentTimeMillis() - loginMsgAt < 3000) {
            ctx.drawText(textRenderer, loginMsg, cx - textRenderer.getWidth(loginMsg) / 2, cy + 56, 0xFFFF7070, false);
        }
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
        return bsodAt > 0 || System.currentTimeMillis() - openTime < BOOT_MS;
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

    private void drawIcon(DrawContext ctx, String name, int x, int y, int size) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(new Identifier("winpc", "textures/gui/icons/" + name + ".png"),
                x, y, size, size, 0f, 0f, 16, 16, 16, 16);
    }

    private String findFilePath(String arg) {
        for (String k : new String[]{arg, "Загрузки/" + arg, "Документы/" + arg}) {
            if (!k.endsWith("/") && cFiles.containsKey(k)) {
                return k;
            }
        }
        return null;
    }

    private String runProgram(String arg) {
        String path = findFilePath(arg);
        if (path == null) {
            return "Не удаётся найти указанный файл.";
        }
        return runContent(path.substring(path.lastIndexOf('/') + 1), cFiles.get(path));
    }

    /** Запускает «программу» по её содержимому. Возвращает сообщение для пользователя. */
    private String runContent(String name, String content) {
        if (content.startsWith("#VIRUS_A")) {
            if (antivirus) {
                return "Антивирус заблокировал угрозу: " + name;
            }
            net("virus_a", "", "", "");
            cFiles.clear();
            eFiles.clear();
            bsodAt = System.currentTimeMillis();
            return "";
        }
        if (content.startsWith("#VIRUS_B:")) {
            if (antivirus) {
                return "Антивирус заблокировал угрозу: " + name;
            }
            net("virus_b", content.substring(9).trim(), "", "");
            return "Запущено: " + name;
        }
        if (content.startsWith("#ANTIVIRUS")) {
            antivirus = true;
            return "Антивирус включён. Угроз не найдено.";
        }
        if (name.toLowerCase().endsWith(".exe")) {
            return "Запущено: " + name;
        }
        return "Это не программа: " + name;
    }

    private String fileIcon(char d, Entry e) {
        String n = e.name().toLowerCase();
        if (!n.endsWith(".exe")) {
            return "notepad";
        }
        String content = files(d).getOrDefault(e.path(), "");
        return (content.startsWith("#VIRUS") && n.contains("virus")) ? "virus" : "computer";
    }

    private static String clip(String s, int n) {
        return s.length() > n ? s.substring(0, n) : s;
    }

    private void net(String op, String a, String b, String c) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(unitPos);
        buf.writeString(op);
        buf.writeString(clip(a, 200));
        buf.writeString(clip(b, 200));
        buf.writeString(clip(c, 5000));
        ClientPlayNetworking.send(WinPcNetworking.NET_OP, buf);
    }

    /** Ответ сервера на сетевой запрос. */
    public void onNetReply(String type, NbtCompound d) {
        if (type.equals("login")) {
            if (d.getBoolean("ok")) {
                loadData(d);
                locked = false;
            } else {
                loginMsg = "Неверный пароль";
                loginMsgAt = System.currentTimeMillis();
            }
            pw.setLength(0);
            return;
        }
        for (Win w : new ArrayList<>(windows)) {
            w.onReply(type, d);
        }
    }

    private void button(DrawContext ctx, int x, int y, int w, String label) {
        ctx.fill(x, y, x + w, y + 14, 0xFFDDE6F0);
        ctx.drawBorder(x, y, w, 14, 0xFF7F9DB8);
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 3, 0xFF000000, false);
    }

    // ------------------------------------------------------------ рисование

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (bsodAt > 0) {
            if (System.currentTimeMillis() - bsodAt > 4500) {
                close();
                return;
            }
            ctx.fill(0, 0, width, height, 0xFF0000AA);
            ctx.drawText(textRenderer, ":(", 16, 16, 0xFFFFFFFF, false);
            ctx.drawText(textRenderer, "Windows повреждена вирусом.", 16, 32, 0xFFFFFFFF, false);
            ctx.drawText(textRenderer, "Все данные на дисках уничтожены.", 16, 44, 0xFFFFFFFF, false);
            return;
        }
        long t = System.currentTimeMillis() - openTime;
        if (t < BOOT_MS) {
            renderBoot(ctx, t);
            return;
        }
        if (locked) {
            renderLogin(ctx);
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
            int ix = ICON_X + (i / 4) * 80;
            int iy = 12 + (i % 4) * 54;
            if (ICON_TEX[i] != null) {
                drawIcon(ctx, ICON_TEX[i], ix, iy, 32);
            } else {
                ctx.fill(ix, iy, ix + 32, iy + 32, ICON_COLORS[i]);
                ctx.drawBorder(ix, iy, 32, 32, 0xFFFFFFFF);
            }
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
            if (w.icon != null) {
                drawIcon(ctx, w.icon, bx + 3, tb + 6, 12);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(w.title, 62), bx + 18, tb + 8, 0xFFFFFFFF, false);
            } else {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(w.title, 76), bx + 4, tb + 8, 0xFFFFFFFF, false);
            }
            bx += 88;
        }

        String clock = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        ctx.drawText(textRenderer, clock, width - textRenderer.getWidth(clock) - 6, tb + 8, 0xFFFFFFFF, false);
        if (!notice.isEmpty() && System.currentTimeMillis() < noticeUntil) {
            int nw = textRenderer.getWidth(notice) + 10;
            ctx.fill(width - nw - 4, tb - 22, width - 4, tb - 6, 0xFF202020);
            ctx.drawBorder(width - nw - 4, tb - 22, nw, 16, 0xFFFFFFFF);
            ctx.drawText(textRenderer, notice, width - nw + 1, tb - 18, 0xFFFFFFFF, false);
        }

        if (startOpen) {
            int menuH = (APPS.length + 1) * ROW + 8;
            int menuY = tb - menuH;
            ctx.fill(MENU_X, menuY, MENU_X + MENU_W, tb, 0xFFE6EEF7);
            ctx.drawBorder(MENU_X, menuY, MENU_W, menuH, 0xFF3A5A85);
            for (int i = 0; i <= APPS.length; i++) {
                int ry = menuY + 4 + i * ROW;
                boolean hover = mx >= MENU_X && mx < MENU_X + MENU_W && my >= ry && my < ry + ROW;
                if (hover) {
                    ctx.fill(MENU_X + 2, ry, MENU_X + MENU_W - 2, ry + ROW, 0xFFBBD6F2);
                }
                String name = i < APPS.length ? APPS[i] : "Завершение работы";
                int tx = MENU_X + 10;
                if (i < APPS.length && APP_ICON[i] != null) {
                    drawIcon(ctx, APP_ICON[i], MENU_X + 6, ry + 2, 14);
                    tx = MENU_X + 28;
                }
                ctx.drawText(textRenderer, name, tx, ry + 5, i < APPS.length ? 0xFF000000 : 0xFF8B1A1A, false);
            }
        }
    }

    // ------------------------------------------------------------ мышь

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (booting() || locked) {
            return true;
        }
        int x = (int) mouseX;
        int y = (int) mouseY;
        int tb = height - TASKBAR;

        if (startOpen) {
            int menuH = (APPS.length + 1) * ROW + 8;
            int menuY = tb - menuH;
            if (x >= MENU_X && x < MENU_X + MENU_W && y >= menuY && y < tb) {
                int rel = y - menuY - 4;
                if (rel >= 0) {
                    int idx = rel / ROW;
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
                    w.click(x, y, button);
                }
                return true;
            }
        }

        for (int i = 0; i < ICON_LABELS.length; i++) {
            int ix = ICON_X + (i / 4) * 80;
            int iy = 12 + (i % 4) * 54;
            if (x >= ix - 24 && x < ix + 56 && y >= iy && y < iy + 50) {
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
        if (!booting() && !locked && !windows.isEmpty()) {
            windows.get(windows.size() - 1).dragged((int) mouseX, (int) mouseY, button);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = null;
        if (!windows.isEmpty()) {
            windows.get(windows.size() - 1).released();
        }
        return true;
    }

    // ------------------------------------------------------------ клавиатура

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (locked && !booting()) {
            if (chr >= 32 && chr != 127 && pw.length() < 20) {
                pw.append(chr);
            }
            return true;
        }
        if (!booting() && !windows.isEmpty()) {
            windows.get(windows.size() - 1).charTyped(chr);
            return true;
        }
        return super.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (locked && !booting() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && pw.length() > 0) {
                pw.deleteCharAt(pw.length() - 1);
            } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                net("login", pw.toString(), "", "");
            }
            return true;
        }
        if (!booting() && !windows.isEmpty() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            windows.get(windows.size() - 1).key(keyCode);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ------------------------------------------------------------ программы

    @Override
    public void filesDragged(List<java.nio.file.Path> paths) {
        if (booting() || locked || paths.isEmpty()) {
            return;
        }
        Player player = null;
        for (Win w : windows) {
            if (w instanceof Player pl) {
                player = pl;
            }
        }
        if (player == null) {
            player = new Player();
            windows.add(player);
        } else {
            windows.remove(player);
            windows.add(player);
        }
        player.load(paths.get(0));
    }

    private void openApp(int index) {
        switch (index) {
            case 0 -> windows.add(new Explorer());
            case 1 -> windows.add(new Notepad(' ', null, ""));
            case 2 -> windows.add(new Cmd());
            case 3 -> windows.add(new Minesweeper());
            case 4 -> windows.add(new Solitaire());
            case 5 -> windows.add(new Browser());
            case 6 -> windows.add(new Messenger());
            case 7 -> windows.add(new Calculator());
            case 8 -> windows.add(new Paint(' ', null, null));
            case 9 -> windows.add(new Player());
            default -> { }
        }
    }

    private abstract class Win {
        String title;
        String icon;
        boolean active;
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
            this.active = active;
            ctx.fill(wx - 1, wy - 1, wx + ww + 1, wy + wh + 1, 0xFF1A3A5C);
            ctx.fillGradient(wx, wy, wx + ww, wy + 20,
                    active ? 0xFF6FA8DC : 0xFF9DB8D2, active ? 0xFF3B78B8 : 0xFF7F9DB8);
            int tx = wx + 6;
            if (icon != null) {
                drawIcon(ctx, icon, wx + 4, wy + 4, 12);
                tx = wx + 20;
            }
            ctx.drawText(textRenderer, textRenderer.trimToWidth(title, ww - 30 - (tx - wx - 6)), tx, wy + 6, 0xFFFFFFFF, true);
            ctx.fill(wx + ww - 20, wy + 3, wx + ww - 4, wy + 17, 0xFFC94A3A);
            ctx.drawText(textRenderer, "x", wx + ww - 14, wy + 5, 0xFFFFFFFF, false);
            ctx.fill(wx, wy + 20, wx + ww, wy + wh, 0xFFF0F0F0);
            renderBody(ctx, wx + 2, wy + 22, ww - 4, wh - 24);
        }

        abstract void renderBody(DrawContext ctx, int bx, int by, int bw, int bh);

        void click(int mx, int my, int button) { }

        void onReply(String type, NbtCompound d) { }

        void dragged(int mx, int my, int button) { }

        void released() { }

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
            this.icon = "notepad";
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
            button(ctx, bx + 76, by + 1, 50, "Печать");
            if (System.currentTimeMillis() - savedAt < 4000) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(note, bw - 134), bx + 130, by + 4, 0xFF1E7A34, false);
            } else if (path != null) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(drive + ":/" + path, bw - 134),
                        bx + 130, by + 4, 0xFF606060, false);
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
        void click(int mx, int my, int button) {
            if (button != 0) {
                return;
            }
            int bx = wx + 2;
            int by = wy + 22;
            if (my >= by && my < by + 16 && mx >= bx + 2 && mx < bx + 72) {
                save();
            } else if (my >= by && my < by + 16 && mx >= bx + 76 && mx < bx + 126) {
                String doc = path == null ? "Документ" : path.substring(path.lastIndexOf('/') + 1).replaceAll("\\.[^.]*$", "");
                net("print", doc, "", text.toString());
            }
        }

        @Override
        void onReply(String type, NbtCompound d) {
            if (type.equals("print")) {
                note = d.getString("text");
                savedAt = System.currentTimeMillis();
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
            this.icon = "cmd";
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

        private void makeVirus(String kind) {
            String name;
            String content;
            if (kind.equals("a")) {
                name = "virus_a.exe";
                content = "#VIRUS_A";
            } else if (kind.equals("b")) {
                if (address.isEmpty()) {
                    lines.add("Нет сетевого адреса.");
                    return;
                }
                name = "virus_b.exe";
                content = "#VIRUS_B:" + address;
            } else {
                lines.add("Использование: makevirus a   или   makevirus b");
                return;
            }
            if (saveFile('C', "Загрузки/" + name, content)) {
                lines.add("Создан файл Загрузки/" + name);
            } else {
                lines.add("Диск полон.");
            }
        }

        private void upload(String args) {
            String[] p = args.split("\\s+");
            if (p.length < 2) {
                lines.add("Использование: upload <сайт.net> <файл> [новое_имя]");
                return;
            }
            String domain = p[0].toLowerCase();
            if (!domain.contains(".")) {
                domain = domain + ".net";
            }
            String path = findFilePath(p[1]);
            if (path == null) {
                lines.add("Файл не найден: " + p[1]);
                return;
            }
            String name = p.length > 2 ? p[2] : path.substring(path.lastIndexOf('/') + 1);
            net("site_upload", domain, name, cFiles.get(path));
        }

        @Override
        void onReply(String type, NbtCompound d) {
            switch (type) {
                case "msg", "upload", "pass" -> lines.add(d.getString("text"));
                case "inbox" -> {
                    NbtList l = d.getList("list", NbtElement.STRING_TYPE);
                    if (l.isEmpty()) {
                        lines.add("Новых сообщений нет.");
                    }
                    for (int i = 0; i < l.size(); i++) {
                        String m = l.getString(i);
                        int k = m.indexOf('|');
                        String from = k < 0 ? "?" : m.substring(0, k);
                        String body = k < 0 ? m : m.substring(k + 1);
                        lines.add((from.startsWith("Вы") ? "" : "От ") + from + ": " + body);
                    }
                }
                default -> { }
            }
        }

        private void run(String c) {
            if (c.isEmpty()) {
                return;
            }
            String low = c.toLowerCase();
            if (low.equals("help")) {
                lines.add("HELP, VER, CLS, DATE, TIME, DIR, TYPE <файл>, WHOAMI, ECHO, EXIT");
                lines.add("IPCONFIG, MSG <адрес> <текст>, INBOX, RUN <файл>");
                lines.add("MAKEVIRUS A|B, UPLOAD <сайт.net> <файл> [имя]");
                lines.add("PASSWD <пароль> - задать пароль (без пароля - убрать)");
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
            } else if (low.equals("passwd")) {
                net("set_pass", "", "", "");
            } else if (low.startsWith("passwd ")) {
                net("set_pass", c.substring(7).trim(), "", "");
            } else if (low.equals("ipconfig")) {
                lines.add("Адрес IPv4 . . . . . . : " + (address.isEmpty() ? "не назначен" : address));
            } else if (low.startsWith("msg ")) {
                String[] parts = c.split("\\s+", 3);
                if (parts.length < 3) {
                    lines.add("Использование: msg <адрес> <текст>");
                } else {
                    net("msg", parts[1], parts[2], "");
                }
            } else if (low.equals("inbox")) {
                net("inbox", "", "", "");
            } else if (low.startsWith("makevirus ")) {
                makeVirus(low.substring(10).trim());
            } else if (low.startsWith("upload ")) {
                upload(c.substring(7).trim());
            } else if (low.startsWith("run ")) {
                String res = runProgram(c.substring(4).trim());
                if (!res.isEmpty()) {
                    lines.add(res);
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
            this.icon = "computer";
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
                String ic = drive == ' ' ? "computer" : (e.dir() ? "folder" : fileIcon(drive, e));
                drawIcon(ctx, ic, bx + 6, ry, 10);
                ctx.drawText(textRenderer, textRenderer.trimToWidth(e.name(), bw - 26), bx + 20, ry + 1, 0xFF000000, false);
            }
        }

        @Override
        void click(int mx, int my, int button) {
            if (button != 0) {
                return;
            }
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
            } else if (e.name().toLowerCase().endsWith(".pnt")) {
                windows.add(new Paint(drive, e.path(), files(drive).getOrDefault(e.path(), "")));
            } else if (e.name().toLowerCase().endsWith(".exe")) {
                String msg = runContent(e.name(), files(drive).getOrDefault(e.path(), ""));
                if (!msg.isEmpty()) {
                    say(msg);
                }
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

    // ------------------------------------------------------------ игры

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private class Minesweeper extends Win {
        private static final int N = 9;
        private static final int MINES = 10;
        private static final int CELL = 14;
        private static final int[] NUM_COLORS = {0, 0xFF0000FF, 0xFF008000, 0xFFFF0000, 0xFF000080,
                0xFF800000, 0xFF008080, 0xFF000000, 0xFF808080};

        private final boolean[][] mine = new boolean[N][N];
        private final boolean[][] open = new boolean[N][N];
        private final boolean[][] flag = new boolean[N][N];
        private final java.util.Random rnd = new java.util.Random();
        private boolean placed;
        private boolean over;
        private boolean won;
        private long startAt;
        private long endAt;

        Minesweeper() {
            super("Сапёр", 134, 178);
        }

        private void reset() {
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    mine[r][c] = false;
                    open[r][c] = false;
                    flag[r][c] = false;
                }
            }
            placed = false;
            over = false;
            won = false;
        }

        private void place(int sr, int sc) {
            int count = 0;
            while (count < MINES) {
                int r = rnd.nextInt(N);
                int c = rnd.nextInt(N);
                if (mine[r][c] || (r == sr && c == sc)) {
                    continue;
                }
                mine[r][c] = true;
                count++;
            }
            placed = true;
            startAt = System.currentTimeMillis();
        }

        private int near(int r, int c) {
            int n = 0;
            for (int dr = -1; dr <= 1; dr++) {
                for (int dc = -1; dc <= 1; dc++) {
                    int rr = r + dr;
                    int cc = c + dc;
                    if (rr >= 0 && cc >= 0 && rr < N && cc < N && mine[rr][cc]) {
                        n++;
                    }
                }
            }
            return n;
        }

        private void flood(int r, int c) {
            java.util.Deque<int[]> st = new java.util.ArrayDeque<>();
            st.push(new int[]{r, c});
            while (!st.isEmpty()) {
                int[] p = st.pop();
                int rr = p[0];
                int cc = p[1];
                if (rr < 0 || cc < 0 || rr >= N || cc >= N || open[rr][cc] || flag[rr][cc] || mine[rr][cc]) {
                    continue;
                }
                open[rr][cc] = true;
                if (near(rr, cc) == 0) {
                    for (int dr = -1; dr <= 1; dr++) {
                        for (int dc = -1; dc <= 1; dc++) {
                            st.push(new int[]{rr + dr, cc + dc});
                        }
                    }
                }
            }
        }

        private void checkWin() {
            int closed = 0;
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    if (!open[r][c]) {
                        closed++;
                    }
                }
            }
            if (closed == MINES) {
                won = true;
                over = true;
                endAt = System.currentTimeMillis();
            }
        }

        private int flagCount() {
            int n = 0;
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    if (flag[r][c]) {
                        n++;
                    }
                }
            }
            return n;
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFFC0C0C0);
            int left = Math.max(0, MINES - flagCount());
            ctx.drawText(textRenderer, String.format("%03d", left), bx + 6, by + 7, 0xFFCC0000, false);
            long end = over ? endAt : System.currentTimeMillis();
            int secs = placed ? (int) Math.min(999, (end - startAt) / 1000) : 0;
            String ts = String.format("%03d", secs);
            ctx.drawText(textRenderer, ts, bx + bw - textRenderer.getWidth(ts) - 6, by + 7, 0xFFCC0000, false);
            int fx = bx + bw / 2 - 8;
            ctx.fill(fx, by + 3, fx + 16, by + 19, 0xFFE8D820);
            ctx.drawBorder(fx, by + 3, 16, 16, 0xFF606060);
            String face = won ? "B)" : (over ? ":(" : ":)");
            ctx.drawText(textRenderer, face, fx + (16 - textRenderer.getWidth(face)) / 2, by + 8, 0xFF000000, false);

            int gx = bx + (bw - N * CELL) / 2;
            int gy = by + 24;
            for (int r = 0; r < N; r++) {
                for (int c = 0; c < N; c++) {
                    int x = gx + c * CELL;
                    int y = gy + r * CELL;
                    if (open[r][c]) {
                        ctx.fill(x, y, x + CELL, y + CELL, 0xFFDADADA);
                        ctx.drawBorder(x, y, CELL, CELL, 0xFF9A9A9A);
                        int n = near(r, c);
                        if (n > 0) {
                            String s = String.valueOf(n);
                            ctx.drawText(textRenderer, s, x + (CELL - textRenderer.getWidth(s)) / 2, y + 3, NUM_COLORS[n], false);
                        }
                    } else {
                        ctx.fill(x, y, x + CELL, y + CELL, 0xFFBDBDBD);
                        ctx.fill(x, y, x + CELL, y + 1, 0xFFFFFFFF);
                        ctx.fill(x, y, x + 1, y + CELL, 0xFFFFFFFF);
                        ctx.fill(x, y + CELL - 1, x + CELL, y + CELL, 0xFF7B7B7B);
                        ctx.fill(x + CELL - 1, y, x + CELL, y + CELL, 0xFF7B7B7B);
                        if (flag[r][c]) {
                            ctx.drawText(textRenderer, "F", x + 4, y + 3, 0xFFCC0000, false);
                        } else if (over && mine[r][c]) {
                            ctx.drawText(textRenderer, "*", x + 5, y + 3, 0xFF000000, false);
                        }
                    }
                }
            }
        }

        @Override
        void click(int mx, int my, int button) {
            int bx = wx + 2;
            int by = wy + 22;
            int bw = ww - 4;
            if (in(mx, my, bx + bw / 2 - 8, by + 3, 16, 16)) {
                reset();
                return;
            }
            int gx = bx + (bw - N * CELL) / 2;
            int gy = by + 24;
            if (over || mx < gx || my < gy) {
                return;
            }
            int c = (mx - gx) / CELL;
            int r = (my - gy) / CELL;
            if (c >= N || r >= N) {
                return;
            }
            if (button == 1) {
                if (!open[r][c]) {
                    flag[r][c] = !flag[r][c];
                }
                return;
            }
            if (button != 0 || flag[r][c]) {
                return;
            }
            if (!placed) {
                place(r, c);
            }
            if (mine[r][c]) {
                open[r][c] = true;
                over = true;
                endAt = System.currentTimeMillis();
            } else {
                flood(r, c);
                checkWin();
            }
        }
    }

    private class Solitaire extends Win {
        private static final int CW = 22;
        private static final int CH = 30;
        private static final int GAP = 4;
        private static final int DOWN = 3;
        private static final int UP = 9;
        private static final String[] RANKS = {"", "A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};
        private static final String[] SUITS = {"♠", "♥", "♦", "♣"};

        // карта: {масть, достоинство, лицом вверх (1/0)}
        private final List<List<int[]>> tab = new ArrayList<>();
        private final List<int[]> stock = new ArrayList<>();
        private final List<int[]> waste = new ArrayList<>();
        private final List<List<int[]>> found = new ArrayList<>();
        private int selKind = 0; // 1 — сброс, 2 — стопка стола, 3 — основание
        private int selA = -1;
        private int selB = -1;

        Solitaire() {
            super("Косынка", 196, 226);
            deal();
        }

        private void deal() {
            List<int[]> deck = new ArrayList<>();
            for (int s = 0; s < 4; s++) {
                for (int r = 1; r <= 13; r++) {
                    deck.add(new int[]{s, r, 0});
                }
            }
            java.util.Collections.shuffle(deck);
            tab.clear();
            for (int col = 0; col < 7; col++) {
                List<int[]> pile = new ArrayList<>();
                for (int k = 0; k <= col; k++) {
                    int[] card = deck.remove(deck.size() - 1);
                    card[2] = k == col ? 1 : 0;
                    pile.add(card);
                }
                tab.add(pile);
            }
            stock.clear();
            stock.addAll(deck);
            waste.clear();
            found.clear();
            for (int i = 0; i < 4; i++) {
                found.add(new ArrayList<>());
            }
            selKind = 0;
        }

        private boolean red(int[] c) {
            return c[0] == 1 || c[0] == 2;
        }

        private int colX(int bx, int col) {
            return bx + 4 + col * (CW + GAP);
        }

        private void drawCard(DrawContext ctx, int x, int y, int[] c, boolean sel) {
            ctx.fill(x, y, x + CW, y + CH, 0xFFFFFFFF);
            ctx.drawBorder(x, y, CW, CH, sel ? 0xFFFFD700 : 0xFF404040);
            ctx.drawText(textRenderer, RANKS[c[1]] + SUITS[c[0]], x + 2, y + 2, red(c) ? 0xFFCC0000 : 0xFF000000, false);
        }

        private void drawBack(DrawContext ctx, int x, int y) {
            ctx.fill(x, y, x + CW, y + CH, 0xFF2D4F9E);
            ctx.drawBorder(x, y, CW, CH, 0xFFFFFFFF);
        }

        private void drawSlot(DrawContext ctx, int x, int y) {
            ctx.drawBorder(x, y, CW, CH, 0xFF3FA05E);
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFF1E7A3C);
            int ty = by + 4;
            int tabY = by + 4 + CH + 6;

            if (stock.isEmpty()) {
                drawSlot(ctx, colX(bx, 0), ty);
            } else {
                drawBack(ctx, colX(bx, 0), ty);
            }
            if (waste.isEmpty()) {
                drawSlot(ctx, colX(bx, 1), ty);
            } else {
                drawCard(ctx, colX(bx, 1), ty, waste.get(waste.size() - 1), selKind == 1);
            }
            int total = 0;
            for (int f = 0; f < 4; f++) {
                List<int[]> p = found.get(f);
                total += p.size();
                if (p.isEmpty()) {
                    drawSlot(ctx, colX(bx, 3 + f), ty);
                } else {
                    drawCard(ctx, colX(bx, 3 + f), ty, p.get(p.size() - 1), selKind == 3 && selA == f);
                }
            }
            for (int col = 0; col < 7; col++) {
                List<int[]> pile = tab.get(col);
                int x = colX(bx, col);
                int y = tabY;
                if (pile.isEmpty()) {
                    drawSlot(ctx, x, y);
                }
                for (int i = 0; i < pile.size(); i++) {
                    int[] c = pile.get(i);
                    if (c[2] == 1) {
                        drawCard(ctx, x, y, c, selKind == 2 && selA == col && i >= selB);
                        y += UP;
                    } else {
                        drawBack(ctx, x, y);
                        y += DOWN;
                    }
                }
            }
            if (total == 52) {
                ctx.fill(bx + 30, by + bh / 2 - 12, bx + bw - 30, by + bh / 2 + 12, 0xFF000000);
                String s = "Вы выиграли!";
                ctx.drawText(textRenderer, s, bx + (bw - textRenderer.getWidth(s)) / 2, by + bh / 2 - 4, 0xFFFFD700, false);
            }
        }

        @Override
        void click(int mx, int my, int button) {
            if (button != 0) {
                selKind = 0;
                return;
            }
            int bx = wx + 2;
            int by = wy + 22;
            int ty = by + 4;
            int tabY = by + 4 + CH + 6;

            if (in(mx, my, colX(bx, 0), ty, CW, CH)) {
                if (!stock.isEmpty()) {
                    int[] c = stock.remove(stock.size() - 1);
                    c[2] = 1;
                    waste.add(c);
                } else {
                    while (!waste.isEmpty()) {
                        int[] c = waste.remove(waste.size() - 1);
                        c[2] = 0;
                        stock.add(c);
                    }
                }
                selKind = 0;
                return;
            }
            if (in(mx, my, colX(bx, 1), ty, CW, CH)) {
                if (!waste.isEmpty()) {
                    selKind = 1;
                    selA = 0;
                    selB = 0;
                }
                return;
            }
            for (int f = 0; f < 4; f++) {
                if (in(mx, my, colX(bx, 3 + f), ty, CW, CH)) {
                    if (selKind != 0) {
                        moveToFoundation(f);
                    } else if (!found.get(f).isEmpty()) {
                        selKind = 3;
                        selA = f;
                    }
                    return;
                }
            }
            for (int col = 0; col < 7; col++) {
                int x = colX(bx, col);
                if (mx >= x && mx < x + CW && my >= tabY) {
                    clickTableau(col, my, tabY);
                    return;
                }
            }
        }

        private int[] selectedTop() {
            if (selKind == 1) {
                return waste.isEmpty() ? null : waste.get(waste.size() - 1);
            }
            if (selKind == 2) {
                return tab.get(selA).get(selB);
            }
            if (selKind == 3) {
                List<int[]> p = found.get(selA);
                return p.isEmpty() ? null : p.get(p.size() - 1);
            }
            return null;
        }

        private void removeSelected() {
            if (selKind == 1) {
                waste.remove(waste.size() - 1);
            } else if (selKind == 2) {
                List<int[]> src = tab.get(selA);
                src.subList(selB, src.size()).clear();
                if (!src.isEmpty()) {
                    src.get(src.size() - 1)[2] = 1;
                }
            } else if (selKind == 3) {
                List<int[]> p = found.get(selA);
                p.remove(p.size() - 1);
            }
        }

        private void moveToFoundation(int f) {
            if (selKind == 3) {
                selKind = 0;
                return;
            }
            if (selKind == 2 && selB != tab.get(selA).size() - 1) {
                selKind = 0;
                return;
            }
            int[] card = selectedTop();
            List<int[]> pile = found.get(f);
            boolean ok = card != null && (pile.isEmpty()
                    ? card[1] == 1
                    : pile.get(pile.size() - 1)[0] == card[0] && pile.get(pile.size() - 1)[1] == card[1] + 1);
            if (ok) {
                removeSelected();
                pile.add(card);
            }
            selKind = 0;
        }

        private void clickTableau(int col, int my, int tabY) {
            List<int[]> pile = tab.get(col);
            int idx = -1;
            int[] tops = new int[pile.size()];
            int y = tabY;
            for (int i = 0; i < pile.size(); i++) {
                tops[i] = y;
                y += pile.get(i)[2] == 1 ? UP : DOWN;
            }
            for (int i = pile.size() - 1; i >= 0; i--) {
                int vis = i == pile.size() - 1 ? CH : (pile.get(i)[2] == 1 ? UP : DOWN);
                if (my >= tops[i] && my < tops[i] + vis) {
                    idx = i;
                    break;
                }
            }
            if (selKind == 0) {
                if (idx >= 0 && pile.get(idx)[2] == 1) {
                    selKind = 2;
                    selA = col;
                    selB = idx;
                }
                return;
            }
            if (selKind == 2 && selA == col) {
                if (idx >= 0 && pile.get(idx)[2] == 1) {
                    selB = idx;
                } else {
                    selKind = 0;
                }
                return;
            }
            List<int[]> moving = new ArrayList<>();
            if (selKind == 1 || selKind == 3) {
                int[] c = selectedTop();
                if (c != null) {
                    moving.add(c);
                }
            } else {
                moving.addAll(tab.get(selA).subList(selB, tab.get(selA).size()));
            }
            boolean ok = false;
            if (!moving.isEmpty()) {
                int[] first = moving.get(0);
                if (pile.isEmpty()) {
                    ok = first[1] == 13;
                } else {
                    int[] top = pile.get(pile.size() - 1);
                    ok = top[2] == 1 && red(top) != red(first) && top[1] == first[1] + 1;
                }
            }
            if (ok) {
                removeSelected();
                pile.addAll(moving);
                selKind = 0;
            } else if (idx >= 0 && pile.get(idx)[2] == 1) {
                selKind = 2;
                selA = col;
                selB = idx;
            } else {
                selKind = 0;
            }
        }
    }

    // ------------------------------------------------------------ браузер

    private class Browser extends Win {
        private static final int VIEW = 0;
        private static final int CREATE = 1;

        private int mode = VIEW;
        private String domain = "home.net";
        private final StringBuilder addr = new StringBuilder("home.net");
        private boolean addrFocus = true;
        private boolean loaded = false;
        private boolean found = false;
        private String pageTitle = "";
        private String pageText = "";
        private final List<String> files = new ArrayList<>();
        private final List<String> sites = new ArrayList<>();
        private String status = "";
        private long statusAt = 0;
        private final StringBuilder fDomain = new StringBuilder();
        private final StringBuilder fTitle = new StringBuilder();
        private final StringBuilder fText = new StringBuilder();
        private int focus = 0;
        private final List<int[]> hits = new ArrayList<>();

        Browser() {
            super("Браузер", 360, 230);
            this.icon = "browser";
            go("home.net");
        }

        private void say(String s) {
            status = s;
            statusAt = System.currentTimeMillis();
        }

        private void go(String raw) {
            String d = raw.trim().toLowerCase();
            if (d.isEmpty()) {
                return;
            }
            if (!d.contains(".")) {
                d = d + ".net";
            }
            domain = d;
            addr.setLength(0);
            addr.append(d);
            mode = VIEW;
            loaded = false;
            found = false;
            files.clear();
            pageTitle = "";
            pageText = "";
            net("site_get", d, "", "");
            if (d.equals("home.net")) {
                net("sites", "", "", "");
            }
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFFFFFFFF);
            ctx.fill(bx, by, bx + bw, by + 18, 0xFFE4ECF5);
            hits.clear();
            button(ctx, bx + 2, by + 2, 44, "Домой");
            int boxX = bx + 50;
            int boxW = bw - 50 - 98;
            ctx.fill(boxX, by + 2, boxX + boxW, by + 16, 0xFFFFFFFF);
            ctx.drawBorder(boxX, by + 2, boxW, 14, addrFocus && mode == VIEW ? 0xFF3B78B8 : 0xFF7F9DB8);
            String at = addr + ((addrFocus && mode == VIEW && (System.currentTimeMillis() / 500) % 2 == 0) ? "_" : "");
            ctx.drawText(textRenderer, textRenderer.trimToWidth(at, boxW - 6), boxX + 3, by + 5, 0xFF000000, false);
            button(ctx, bx + bw - 94, by + 2, 34, "Идти");
            button(ctx, bx + bw - 58, by + 2, 56, "Создать");

            if (mode == CREATE) {
                renderCreate(ctx, bx, by, bw, bh);
                return;
            }

            int y = by + 24;
            if (!loaded) {
                ctx.drawText(textRenderer, "Загрузка...", bx + 6, y, 0xFF606060, false);
            } else if (!found) {
                ctx.drawText(textRenderer, "Сайт не найден: " + domain, bx + 6, y, 0xFFB02020, false);
            } else {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(pageTitle, bw - 12), bx + 6, y, 0xFF1A3A5C, false);
                y += 14;
                for (OrderedText line : textRenderer.wrapLines(StringVisitable.plain(pageText), bw - 12)) {
                    if (y > by + bh - 26) {
                        break;
                    }
                    ctx.drawText(textRenderer, line, bx + 6, y, 0xFF000000, false);
                    y += 10;
                }
                y += 6;
                if (domain.equals("home.net")) {
                    ctx.drawText(textRenderer, "Сайты:", bx + 6, y, 0xFF606060, false);
                    y += 12;
                    for (int i = 0; i < sites.size() && y < by + bh - 24; i++) {
                        String s = sites.get(i);
                        int k = s.indexOf('|');
                        String label = k < 0 ? s : s.substring(0, k) + " — " + s.substring(k + 1);
                        ctx.drawText(textRenderer, textRenderer.trimToWidth(label, bw - 20), bx + 10, y, 0xFF1A5FB4, false);
                        hits.add(new int[]{y, 0, i});
                        y += 11;
                    }
                } else if (!files.isEmpty()) {
                    ctx.drawText(textRenderer, "Файлы (нажмите, чтобы скачать):", bx + 6, y, 0xFF606060, false);
                    y += 12;
                    for (int i = 0; i < files.size() && y < by + bh - 24; i++) {
                        ctx.drawText(textRenderer, "↓ " + files.get(i), bx + 10, y, 0xFF1A5FB4, false);
                        hits.add(new int[]{y, 1, i});
                        y += 11;
                    }
                }
            }
            if (System.currentTimeMillis() - statusAt < 4000) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(status, bw - 12), bx + 6, by + bh - 11, 0xFF1E7A34, false);
            }
        }

        private void drawField(DrawContext ctx, int x, int y, int w, int h, StringBuilder sb, int idx, boolean multi) {
            ctx.fill(x, y, x + w, y + h, 0xFFFFFFFF);
            ctx.drawBorder(x, y, w, h, focus == idx ? 0xFF3B78B8 : 0xFF7F9DB8);
            String t = sb + ((focus == idx && (System.currentTimeMillis() / 500) % 2 == 0) ? "_" : "");
            if (!multi) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(t, w - 6), x + 3, y + 3, 0xFF000000, false);
            } else {
                int row = 0;
                for (OrderedText l : textRenderer.wrapLines(StringVisitable.plain(t), w - 6)) {
                    if (row * 10 + 13 > h) {
                        break;
                    }
                    ctx.drawText(textRenderer, l, x + 3, y + 3 + row * 10, 0xFF000000, false);
                    row++;
                }
            }
        }

        private void renderCreate(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.drawText(textRenderer, "Адрес сайта (без .net, латиница и цифры):", bx + 6, by + 22, 0xFF1A3A5C, false);
            drawField(ctx, bx + 6, by + 32, bw - 12, 14, fDomain, 0, false);
            ctx.drawText(textRenderer, "Заголовок:", bx + 6, by + 50, 0xFF1A3A5C, false);
            drawField(ctx, bx + 6, by + 60, bw - 12, 14, fTitle, 1, false);
            ctx.drawText(textRenderer, "Текст страницы:", bx + 6, by + 78, 0xFF1A3A5C, false);
            drawField(ctx, bx + 6, by + 88, bw - 12, bh - 88 - 22, fText, 2, true);
            button(ctx, bx + 6, by + bh - 18, 84, "Опубликовать");
            button(ctx, bx + 94, by + bh - 18, 56, "Отмена");
            if (System.currentTimeMillis() - statusAt < 4000) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(status, bw - 164), bx + 156, by + bh - 14, 0xFF1E7A34, false);
            }
        }

        @Override
        void click(int mx, int my, int button) {
            if (button != 0) {
                return;
            }
            int bx = wx + 2;
            int by = wy + 22;
            int bw = ww - 4;
            int bh = wh - 24;
            if (my >= by + 2 && my < by + 16) {
                if (mx >= bx + 2 && mx < bx + 46) {
                    go("home.net");
                } else if (mx >= bx + 50 && mx < bx + bw - 48) {
                    mode = VIEW;
                    addrFocus = true;
                } else if (mx >= bx + bw - 94 && mx < bx + bw - 60) {
                    go(addr.toString());
                } else if (mx >= bx + bw - 58 && mx < bx + bw - 2) {
                    mode = CREATE;
                    focus = 0;
                    addrFocus = false;
                }
                return;
            }
            if (mode == CREATE) {
                if (in(mx, my, bx + 6, by + 32, bw - 12, 14)) {
                    focus = 0;
                } else if (in(mx, my, bx + 6, by + 60, bw - 12, 14)) {
                    focus = 1;
                } else if (in(mx, my, bx + 6, by + 88, bw - 12, bh - 88 - 22)) {
                    focus = 2;
                } else if (in(mx, my, bx + 6, by + bh - 18, 84, 14)) {
                    String d = fDomain.toString().trim();
                    if (d.length() < 2) {
                        say("Адрес слишком короткий");
                    } else {
                        net("site_save", d + ".net", fTitle.toString(), fText.toString());
                    }
                } else if (in(mx, my, bx + 94, by + bh - 18, 56, 14)) {
                    mode = VIEW;
                }
                return;
            }
            for (int[] h : hits) {
                if (my >= h[0] && my < h[0] + 10) {
                    if (h[1] == 0) {
                        String s = sites.get(h[2]);
                        int k = s.indexOf('|');
                        go(k < 0 ? s : s.substring(0, k));
                    } else {
                        net("site_file", domain, files.get(h[2]), "");
                    }
                    return;
                }
            }
        }

        @Override
        void charTyped(char c) {
            if (c < 32 || c == 127) {
                return;
            }
            if (mode == CREATE) {
                if (focus == 0) {
                    boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-';
                    if (ok && fDomain.length() < 20) {
                        fDomain.append(Character.toLowerCase(c));
                    }
                } else if (focus == 1) {
                    if (fTitle.length() < 40) {
                        fTitle.append(c);
                    }
                } else if (fText.length() < 600) {
                    fText.append(c);
                }
            } else if (addrFocus && addr.length() < 40) {
                addr.append(c);
            }
        }

        @Override
        void key(int code) {
            boolean enter = code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER;
            boolean back = code == GLFW.GLFW_KEY_BACKSPACE;
            if (mode == CREATE) {
                StringBuilder sb = focus == 0 ? fDomain : (focus == 1 ? fTitle : fText);
                if (back && sb.length() > 0) {
                    sb.deleteCharAt(sb.length() - 1);
                } else if (enter) {
                    if (focus == 2 && sb.length() < 600) {
                        sb.append('\n');
                    } else {
                        focus = Math.min(2, focus + 1);
                    }
                }
            } else if (addrFocus) {
                if (back && addr.length() > 0) {
                    addr.deleteCharAt(addr.length() - 1);
                } else if (enter) {
                    go(addr.toString());
                }
            }
        }

        @Override
        void onReply(String type, NbtCompound d) {
            switch (type) {
                case "site" -> {
                    if (!d.getString("domain").equals(domain)) {
                        return;
                    }
                    loaded = true;
                    found = d.getBoolean("found");
                    pageTitle = d.getString("title");
                    pageText = d.getString("page");
                    files.clear();
                    NbtList l = d.getList("files", NbtElement.STRING_TYPE);
                    for (int i = 0; i < l.size(); i++) {
                        files.add(l.getString(i));
                    }
                }
                case "sites" -> {
                    sites.clear();
                    NbtList l = d.getList("list", NbtElement.STRING_TYPE);
                    for (int i = 0; i < l.size(); i++) {
                        sites.add(l.getString(i));
                    }
                }
                case "siteres" -> {
                    say(d.getString("text"));
                    if (d.getBoolean("ok")) {
                        go(d.getString("domain"));
                    }
                }
                case "file" -> {
                    if (d.getBoolean("ok")) {
                        String name = d.getString("name");
                        if (saveFile('C', "Загрузки/" + name, d.getString("content"))) {
                            say("Скачано: Загрузки/" + name);
                        } else {
                            say("Диск полон");
                        }
                    } else {
                        say(d.getString("text"));
                    }
                }
                case "upload" -> say(d.getString("text"));
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------ сообщения

    private class Messenger extends Win {
        private final List<String> msgs = new ArrayList<>();
        private final StringBuilder toF = new StringBuilder();
        private final StringBuilder textF = new StringBuilder();
        private int focus = 1;
        private String status = "";
        private long statusAt = 0;
        private long lastPoll = 0;

        Messenger() {
            super("Сообщения", 340, 220);
            net("inbox", "", "", "");
            lastPoll = System.currentTimeMillis();
        }

        private void say(String s) {
            status = s;
            statusAt = System.currentTimeMillis();
        }

        private void send() {
            String to = toF.toString().trim();
            String t = textF.toString().trim();
            if (to.isEmpty() || t.isEmpty()) {
                say("Введите адрес и текст");
                return;
            }
            net("msg", to, t, "");
            textF.setLength(0);
        }

        private void field(DrawContext ctx, int x, int y, int w, StringBuilder sb, int idx) {
            ctx.fill(x, y, x + w, y + 14, 0xFFFFFFFF);
            ctx.drawBorder(x, y, w, 14, focus == idx ? 0xFF3B78B8 : 0xFF7F9DB8);
            String t = sb + ((focus == idx && (System.currentTimeMillis() / 500) % 2 == 0) ? "_" : "");
            ctx.drawText(textRenderer, textRenderer.trimToWidth(t, w - 6, true), x + 3, y + 3, 0xFF000000, false);
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            long now = System.currentTimeMillis();
            if (now - lastPoll > 4000) {
                net("inbox", "", "", "");
                lastPoll = now;
            }
            ctx.fill(bx, by, bx + bw, by + bh, 0xFFFFFFFF);
            ctx.fill(bx, by, bx + bw, by + 18, 0xFFE4ECF5);
            String me = "Мой адрес: " + (address.isEmpty() ? "не назначен" : address);
            ctx.drawText(textRenderer, me, bx + 4, by + 5, 0xFF1A3A5C, false);
            button(ctx, bx + bw - 66, by + 2, 62, "Обновить");

            List<Object[]> rows = new ArrayList<>();
            for (String m : msgs) {
                int k = m.indexOf('|');
                String from = k < 0 ? "?" : m.substring(0, k);
                String body = k < 0 ? m : m.substring(k + 1);
                boolean mine = from.startsWith("Вы");
                String label = mine ? from + ": " + body : "От " + from + ": " + body;
                for (OrderedText l : textRenderer.wrapLines(StringVisitable.plain(label), bw - 10)) {
                    rows.add(new Object[]{l, mine ? 0xFF1A5FB4 : 0xFF000000});
                }
            }
            int listTop = by + 22;
            int listBottom = by + bh - 52;
            int maxRows = Math.max(1, (listBottom - listTop) / 10);
            int start = Math.max(0, rows.size() - maxRows);
            for (int i = start; i < rows.size(); i++) {
                Object[] r = rows.get(i);
                ctx.drawText(textRenderer, (OrderedText) r[0], bx + 5, listTop + (i - start) * 10, (Integer) r[1], false);
            }
            if (msgs.isEmpty()) {
                ctx.drawText(textRenderer, "Сообщений пока нет.", bx + 5, listTop, 0xFF808080, false);
            }

            int y1 = by + bh - 46;
            int y2 = by + bh - 28;
            ctx.drawText(textRenderer, "Кому:", bx + 4, y1 + 3, 0xFF404040, false);
            field(ctx, bx + 40, y1, 130, toF, 0);
            ctx.drawText(textRenderer, "Текст:", bx + 4, y2 + 3, 0xFF404040, false);
            field(ctx, bx + 40, y2, bw - 110, textF, 1);
            button(ctx, bx + bw - 66, y2, 62, "Отправить");
            if (now - statusAt < 4000) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(status, bw - 180), bx + 176, y1 + 3, 0xFF1E7A34, false);
            }
        }

        @Override
        void click(int mx, int my, int button) {
            if (button != 0) {
                return;
            }
            int bx = wx + 2;
            int by = wy + 22;
            int bw = ww - 4;
            int bh = wh - 24;
            int y1 = by + bh - 46;
            int y2 = by + bh - 28;
            if (in(mx, my, bx + bw - 66, by + 2, 62, 14)) {
                net("inbox", "", "", "");
            } else if (in(mx, my, bx + 40, y1, 130, 14)) {
                focus = 0;
            } else if (in(mx, my, bx + 40, y2, bw - 110, 14)) {
                focus = 1;
            } else if (in(mx, my, bx + bw - 66, y2, 62, 14)) {
                send();
            }
        }

        @Override
        void charTyped(char c) {
            if (c < 32 || c == 127) {
                return;
            }
            if (focus == 0) {
                if (((c >= '0' && c <= '9') || c == '.') && toF.length() < 15) {
                    toF.append(c);
                }
            } else if (textF.length() < 200) {
                textF.append(c);
            }
        }

        @Override
        void key(int code) {
            StringBuilder sb = focus == 0 ? toF : textF;
            if (code == GLFW.GLFW_KEY_BACKSPACE && sb.length() > 0) {
                sb.deleteCharAt(sb.length() - 1);
            } else if (code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) {
                if (focus == 0) {
                    focus = 1;
                } else {
                    send();
                }
            }
        }

        @Override
        void onReply(String type, NbtCompound d) {
            if (type.equals("inbox")) {
                msgs.clear();
                NbtList l = d.getList("list", NbtElement.STRING_TYPE);
                for (int i = 0; i < l.size(); i++) {
                    msgs.add(l.getString(i));
                }
            } else if (type.equals("msg")) {
                say(d.getString("text"));
                net("inbox", "", "", "");
            }
        }
    }

    // ------------------------------------------------------------ калькулятор

    private class Calculator extends Win {
        private static final String[][] KEYS = {
                {"C", "←", "±", "/"},
                {"7", "8", "9", "*"},
                {"4", "5", "6", "-"},
                {"1", "2", "3", "+"},
                {"0", ".", "=", "="}};

        private String disp = "0";
        private double acc = 0;
        private char op = 0;
        private boolean fresh = true;

        Calculator() {
            super("Калькулятор", 164, 200);
        }

        private String fmt(double v) {
            if (Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 1e12) {
                return "Ошибка";
            }
            if (v == Math.rint(v)) {
                return String.valueOf((long) v);
            }
            String s = String.format(java.util.Locale.ROOT, "%.8f", v);
            s = s.replaceAll("0+$", "");
            return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
        }

        private void apply() {
            double v;
            try {
                v = Double.parseDouble(disp);
            } catch (NumberFormatException e) {
                v = 0;
            }
            if (op == 0) {
                acc = v;
            } else {
                switch (op) {
                    case '+' -> acc += v;
                    case '-' -> acc -= v;
                    case '*' -> acc *= v;
                    case '/' -> {
                        if (v == 0) {
                            disp = "Деление на 0";
                            acc = 0;
                            op = 0;
                            fresh = true;
                            return;
                        }
                        acc /= v;
                    }
                    default -> { }
                }
            }
            disp = fmt(acc);
        }

        private void press(String k) {
            if (k.length() == 1 && Character.isDigit(k.charAt(0))) {
                if (fresh) {
                    disp = k;
                    fresh = false;
                } else if (disp.length() < 12) {
                    disp = disp.equals("0") ? k : disp + k;
                }
            } else if (k.equals(".")) {
                if (fresh) {
                    disp = "0.";
                    fresh = false;
                } else if (!disp.contains(".")) {
                    disp = disp + ".";
                }
            } else if (k.equals("C")) {
                disp = "0";
                acc = 0;
                op = 0;
                fresh = true;
            } else if (k.equals("←")) {
                if (!fresh && disp.length() > 1) {
                    disp = disp.substring(0, disp.length() - 1);
                } else {
                    disp = "0";
                    fresh = true;
                }
            } else if (k.equals("±")) {
                if (!disp.equals("0") && !disp.equals("Ошибка")) {
                    disp = disp.startsWith("-") ? disp.substring(1) : "-" + disp;
                }
            } else if (k.equals("=")) {
                apply();
                op = 0;
                fresh = true;
            } else {
                apply();
                op = k.charAt(0);
                fresh = true;
            }
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFFE4ECF5);
            ctx.fill(bx + 2, by + 3, bx + bw - 2, by + 25, 0xFFFFFFFF);
            ctx.drawBorder(bx + 2, by + 3, bw - 4, 22, 0xFF7F9DB8);
            String shown = textRenderer.trimToWidth(disp, bw - 14);
            ctx.drawText(textRenderer, shown, bx + bw - 8 - textRenderer.getWidth(shown), by + 10, 0xFF000000, false);
            for (int r = 0; r < KEYS.length; r++) {
                for (int c = 0; c < 4; c++) {
                    if (r == 4 && c == 3) {
                        continue;
                    }
                    String k = KEYS[r][c];
                    int w = (r == 4 && c == 2) ? 76 : 36;
                    int x = bx + 2 + c * 40;
                    int y = by + 30 + r * 28;
                    boolean isOp = "/*-+=C".contains(k);
                    ctx.fill(x, y, x + w, y + 24, isOp ? 0xFFC8D8EC : 0xFFF4F7FB);
                    ctx.drawBorder(x, y, w, 24, 0xFF7F9DB8);
                    ctx.drawText(textRenderer, k, x + (w - textRenderer.getWidth(k)) / 2, y + 8, 0xFF000000, false);
                }
            }
        }

        @Override
        void click(int mx, int my, int button) {
            if (button != 0) {
                return;
            }
            int bx = wx + 2;
            int by = wy + 22;
            if (my < by + 30 || mx < bx + 2) {
                return;
            }
            int r = (my - (by + 30)) / 28;
            int c = (mx - (bx + 2)) / 40;
            if (r < 0 || r >= KEYS.length || c < 0 || c > 3) {
                return;
            }
            if ((my - (by + 30)) % 28 >= 24 || (mx - (bx + 2)) % 40 >= 36 && !(r == 4 && c == 3)) {
                return;
            }
            press(KEYS[r][c]);
        }

        @Override
        void charTyped(char c) {
            if (c >= '0' && c <= '9') {
                press(String.valueOf(c));
            } else if (c == '.' || c == ',') {
                press(".");
            } else if (c == '+' || c == '-' || c == '*' || c == '/') {
                press(String.valueOf(c));
            } else if (c == '=') {
                press("=");
            } else if (c == 'c' || c == 'C') {
                press("C");
            }
        }

        @Override
        void key(int code) {
            if (code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) {
                press("=");
            } else if (code == GLFW.GLFW_KEY_BACKSPACE) {
                press("←");
            }
        }
    }

    // ------------------------------------------------------------ Paint

    private class Paint extends Win {
        private static final int PW = 48;
        private static final int PH = 32;
        private static final int CELL = 5;
        private static final int[] PAL = {0xFF000000, 0xFF7F7F7F, 0xFF880015, 0xFFED1C24, 0xFFFF7F27, 0xFFFFF200,
                0xFF22B14C, 0xFF00A2E8, 0xFF3F48CC, 0xFFA349A4, 0xFFFFFFFF, 0xFFC3C3C3, 0xFFB97A57, 0xFFFFAEC9,
                0xFFFFC90E, 0xFFB5E61D};

        private final int[][] px = new int[PH][PW];
        private int color = 0;
        private int tool = 0;
        private int lastX = -1;
        private int lastY = -1;
        private char drive;
        private String path;
        private String status = "";
        private long statusAt = 0;

        Paint(char drive, String path, String data) {
            super(path == null ? "Рисунок — Paint" : path.substring(path.lastIndexOf('/') + 1) + " — Paint", 256, 232);
            this.drive = drive;
            this.path = path;
            for (int[] row : px) {
                java.util.Arrays.fill(row, 10);
            }
            if (data != null && data.startsWith("#PAINT")) {
                String[] lines = data.split("\n");
                for (int r = 0; r < PH && r + 1 < lines.length; r++) {
                    for (int c = 0; c < PW && c < lines[r + 1].length(); c++) {
                        int v = Character.digit(lines[r + 1].charAt(c), 16);
                        px[r][c] = v < 0 ? 10 : v;
                    }
                }
            }
        }

        private void save() {
            StringBuilder sb = new StringBuilder("#PAINT " + PW + " " + PH + "\n");
            for (int r = 0; r < PH; r++) {
                for (int c = 0; c < PW; c++) {
                    sb.append(Integer.toHexString(px[r][c]));
                }
                sb.append('\n');
            }
            if (path == null) {
                int n = 1;
                String p;
                do {
                    p = "Документы/Рисунок " + n + ".pnt";
                    n++;
                } while (cFiles.containsKey(p));
                drive = 'C';
                path = p;
            }
            if (saveFile(drive, path, sb.toString())) {
                title = path.substring(path.lastIndexOf('/') + 1) + " — Paint";
                status = "Сохранено: " + path;
            } else {
                status = "Диск полон";
            }
            statusAt = System.currentTimeMillis();
        }

        private void dot(int c, int r, int col) {
            if (c >= 0 && c < PW && r >= 0 && r < PH) {
                px[r][c] = col;
            }
        }

        private void floodFill(int c, int r, int col) {
            int target = px[r][c];
            if (target == col) {
                return;
            }
            java.util.Deque<int[]> st = new java.util.ArrayDeque<>();
            st.push(new int[]{c, r});
            while (!st.isEmpty()) {
                int[] p = st.pop();
                int x = p[0];
                int y = p[1];
                if (x < 0 || y < 0 || x >= PW || y >= PH || px[y][x] != target) {
                    continue;
                }
                px[y][x] = col;
                st.push(new int[]{x + 1, y});
                st.push(new int[]{x - 1, y});
                st.push(new int[]{x, y + 1});
                st.push(new int[]{x, y - 1});
            }
        }

        private void paintAt(int mx, int my, int button, boolean drag) {
            int gx = wx + 2 + 4;
            int gy = wy + 22 + 34;
            if (mx < gx || my < gy) {
                lastX = -1;
                return;
            }
            int c = (mx - gx) / CELL;
            int r = (my - gy) / CELL;
            if (c >= PW || r >= PH) {
                lastX = -1;
                return;
            }
            int col = button == 1 ? 10 : color;
            if (tool == 1) {
                if (!drag) {
                    floodFill(c, r, col);
                }
                return;
            }
            if (lastX >= 0) {
                int n = Math.max(Math.abs(c - lastX), Math.abs(r - lastY));
                for (int i = 0; i <= n; i++) {
                    int x = lastX + (n == 0 ? 0 : (c - lastX) * i / n);
                    int y = lastY + (n == 0 ? 0 : (r - lastY) * i / n);
                    dot(x, y, col);
                }
            } else {
                dot(c, r, col);
            }
            lastX = c;
            lastY = r;
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            ctx.fill(bx, by, bx + bw, by + bh, 0xFFE4ECF5);
            button(ctx, bx + 2, by + 1, 50, "Кисть");
            button(ctx, bx + 54, by + 1, 56, "Заливка");
            button(ctx, bx + 112, by + 1, 64, "Очистить");
            button(ctx, bx + 178, by + 1, 66, "Сохранить");
            ctx.drawBorder(tool == 0 ? bx + 2 : bx + 54, by + 1, tool == 0 ? 50 : 56, 14, 0xFF000000);
            for (int i = 0; i < 16; i++) {
                int x = bx + 4 + i * 15;
                ctx.fill(x, by + 18, x + 13, by + 30, PAL[i]);
                ctx.drawBorder(x, by + 18, 13, 12, i == color ? 0xFFFFD700 : 0xFF606060);
            }
            int gx = bx + 4;
            int gy = by + 34;
            for (int r = 0; r < PH; r++) {
                int c = 0;
                while (c < PW) {
                    int v = px[r][c];
                    int e = c + 1;
                    while (e < PW && px[r][e] == v) {
                        e++;
                    }
                    ctx.fill(gx + c * CELL, gy + r * CELL, gx + e * CELL, gy + (r + 1) * CELL, PAL[v]);
                    c = e;
                }
            }
            ctx.drawBorder(gx - 1, gy - 1, PW * CELL + 2, PH * CELL + 2, 0xFF404040);
            if (System.currentTimeMillis() - statusAt < 4000) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth(status, bw - 8), bx + 4, by + bh - 11, 0xFF1E7A34, false);
            }
        }

        @Override
        void click(int mx, int my, int button) {
            int bx = wx + 2;
            int by = wy + 22;
            lastX = -1;
            if (my >= by + 1 && my < by + 15) {
                if (button != 0) {
                    return;
                }
                if (in(mx, my, bx + 2, by + 1, 50, 14)) {
                    tool = 0;
                } else if (in(mx, my, bx + 54, by + 1, 56, 14)) {
                    tool = 1;
                } else if (in(mx, my, bx + 112, by + 1, 64, 14)) {
                    for (int[] row : px) {
                        java.util.Arrays.fill(row, 10);
                    }
                } else if (in(mx, my, bx + 178, by + 1, 66, 14)) {
                    save();
                }
                return;
            }
            if (my >= by + 18 && my < by + 30) {
                int idx = (mx - (bx + 4)) / 15;
                if (mx >= bx + 4 && idx >= 0 && idx < 16 && button == 0) {
                    color = idx;
                }
                return;
            }
            paintAt(mx, my, button, false);
        }

        @Override
        void dragged(int mx, int my, int button) {
            paintAt(mx, my, button, true);
        }

        @Override
        void released() {
            lastX = -1;
        }
    }

    // ------------------------------------------------------------ плеер

    private class Player extends Win {
        private String msg = "";
        private long msgAt = 0;

        Player() {
            super("Плеер", 300, 130);
        }

        void load(java.nio.file.Path p) {
            String n = p.getFileName().toString().toLowerCase();
            if (!n.endsWith(".mp3")) {
                msg = "Нужен файл .mp3";
                msgAt = System.currentTimeMillis();
                return;
            }
            Mp3Player.INSTANCE.play(p);
        }

        @Override
        void renderBody(DrawContext ctx, int bx, int by, int bw, int bh) {
            Mp3Player mp = Mp3Player.INSTANCE;
            ctx.fill(bx, by, bx + bw, by + bh, 0xFF14202E);
            String nm = mp.name().isEmpty() ? "Файл не выбран" : mp.name();
            ctx.drawText(textRenderer, textRenderer.trimToWidth("♪ " + nm, bw - 12), bx + 6, by + 5, 0xFFFFFFFF, false);
            long sec = mp.playedMs() / 1000;
            String state = !mp.isPlaying() ? "Остановлено" : (mp.isPaused() ? "Пауза" : "Воспроизведение");
            String line2 = state + "   " + String.format("%d:%02d", sec / 60, sec % 60);
            int c2 = 0xFF8FD3FF;
            if (!mp.error().isEmpty()) {
                line2 = "Ошибка: " + mp.error();
                c2 = 0xFFFF7070;
            } else if (System.currentTimeMillis() - msgAt < 3000) {
                line2 = msg;
                c2 = 0xFFFFD060;
            }
            ctx.drawText(textRenderer, textRenderer.trimToWidth(line2, bw - 12), bx + 6, by + 17, c2, false);

            boolean live = mp.isPlaying() && !mp.isPaused();
            long t = System.currentTimeMillis();
            for (int i = 0; i < 24; i++) {
                int h = 3;
                if (live) {
                    double a = (Math.sin(t * 0.004 * (1 + i % 5) + i * 1.7) + 1) / 2;
                    double b = (Math.sin(t * 0.0023 + i) + 1.3) / 2.3;
                    h = 3 + (int) (26 * a * b);
                }
                ctx.fill(bx + 8 + i * 11, by + 62 - h, bx + 16 + i * 11, by + 62, 0xFF3CA55C);
            }
            String playLabel = !mp.isPlaying() ? "Играть" : (mp.isPaused() ? "Продолжить" : "Пауза");
            button(ctx, bx + 6, by + 70, 80, playLabel);
            button(ctx, bx + 90, by + 70, 50, "Стоп");
            button(ctx, bx + 144, by + 70, 56, "Громк. -");
            button(ctx, bx + 204, by + 70, 56, "Громк. +");
            ctx.drawText(textRenderer, "Громкость: " + Math.round(mp.volume() * 100) + "%", bx + 6, by + 90, 0xFFC0D8F0, false);
            ctx.drawText(textRenderer, textRenderer.trimToWidth("Перетащите .mp3 файл в окно игры", bw - 12),
                    bx + 6, by + bh - 12, 0xFF8090A0, false);
        }

        @Override
        void click(int mx, int my, int button) {
            if (button != 0) {
                return;
            }
            Mp3Player mp = Mp3Player.INSTANCE;
            int bx = wx + 2;
            int by = wy + 22;
            if (my < by + 70 || my >= by + 84) {
                return;
            }
            if (mx >= bx + 6 && mx < bx + 86) {
                if (!mp.hasTrack()) {
                    msg = "Сначала перетащите файл .mp3";
                    msgAt = System.currentTimeMillis();
                } else if (!mp.isPlaying()) {
                    mp.replay();
                } else {
                    mp.togglePause();
                }
            } else if (mx >= bx + 90 && mx < bx + 140) {
                mp.stop();
            } else if (mx >= bx + 144 && mx < bx + 200) {
                mp.changeVolume(-0.1f);
            } else if (mx >= bx + 204 && mx < bx + 260) {
                mp.changeVolume(0.1f);
            }
        }
    }
}
