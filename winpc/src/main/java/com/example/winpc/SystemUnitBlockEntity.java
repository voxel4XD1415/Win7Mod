package com.example.winpc;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.BlockPos;

import java.util.Map;
import java.util.TreeMap;

/** Диск C: и вставленная флешка (диск E:) системного блока. */
public class SystemUnitBlockEntity extends BlockEntity {
    public static final int MAX_FILES = 64;
    public static final int MAX_LEN = 4000;

    private final Map<String, String> c = new TreeMap<>();
    private final Map<String, String> e = new TreeMap<>();
    private boolean hasFlash = false;
    private String address = "";
    private String password = "";

    public SystemUnitBlockEntity(BlockPos pos, BlockState state) {
        super(WinPcMod.SYSTEM_UNIT_BE, pos, state);
        c.put("Документы/", "");
        c.put("Загрузки/", "");
        c.put("Привет.txt", "Добро пожаловать в Windows 7 Максимальная!");
    }

    private Map<String, String> drive(char d) {
        return d == 'E' ? e : c;
    }

    public boolean hasFlash() {
        return hasFlash;
    }

    /** Выполняет операцию над файлами по запросу клиента. */
    public void applyOp(String op, char drive, String path, String content) {
        if (drive != 'C' && drive != 'E') {
            return;
        }
        if (drive == 'E' && !hasFlash) {
            return;
        }
        if (path.isEmpty() || path.length() > 100 || path.contains("..") || path.contains("\\")) {
            return;
        }
        Map<String, String> m = drive(drive);
        switch (op) {
            case "save" -> {
                if (path.endsWith("/") || content.length() > MAX_LEN) {
                    return;
                }
                if (!m.containsKey(path) && m.size() >= MAX_FILES) {
                    return;
                }
                m.put(path, content);
            }
            case "mkdir" -> {
                String p = path.endsWith("/") ? path : path + "/";
                if (!m.containsKey(p) && m.size() >= MAX_FILES) {
                    return;
                }
                m.put(p, "");
            }
            case "delete" -> {
                m.remove(path);
                if (path.endsWith("/")) {
                    m.keySet().removeIf(k -> k.startsWith(path));
                }
            }
            default -> {
                return;
            }
        }
        markDirty();
    }

    public void insertFlash(ItemStack stack) {
        e.clear();
        NbtCompound tag = stack.getNbt();
        if (tag != null && tag.contains("files", NbtElement.COMPOUND_TYPE)) {
            nbtToMap(tag.getCompound("files"), e);
        }
        hasFlash = true;
        markDirty();
    }

    public ItemStack ejectFlash() {
        ItemStack stack = new ItemStack(WinPcMod.FLASH_DRIVE);
        stack.getOrCreateNbt().put("files", mapToNbt(e));
        e.clear();
        hasFlash = false;
        markDirty();
        return stack;
    }

    public boolean hasPassword() {
        return !password.isEmpty();
    }

    public boolean checkPassword(String p) {
        return password.equals(p);
    }

    public void setPassword(String p) {
        password = p;
        markDirty();
    }

    public String ensureAddress(NetState ns) {
        if (address.isEmpty()) {
            address = ns.newAddress();
            markDirty();
        }
        return address;
    }

    /** Вирус типа А: стирает все диски. */
    public void wipeAll() {
        c.clear();
        e.clear();
        markDirty();
    }

    /** Все файлы диска C: (без папок) для кражи. */
    public Map<String, String> copyFiles() {
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, String> en : c.entrySet()) {
            if (!en.getKey().endsWith("/")) {
                out.put(en.getKey(), en.getValue());
            }
        }
        return out;
    }

    /** Добавляет украденные другими вирусами файлы на диск C:. */
    public int mergeStolen(Map<String, String> files) {
        int n = 0;
        for (Map.Entry<String, String> en : files.entrySet()) {
            if (c.size() >= MAX_FILES) {
                break;
            }
            c.put(en.getKey(), en.getValue());
            n++;
        }
        if (n > 0) {
            markDirty();
        }
        return n;
    }

    /** Содержимое дисков для клиента. */
    public NbtCompound toClientNbt() {
        NbtCompound n = new NbtCompound();
        n.put("c", mapToNbt(c));
        n.put("e", mapToNbt(e));
        n.putBoolean("hasE", hasFlash);
        return n;
    }

    private static NbtCompound mapToNbt(Map<String, String> m) {
        NbtCompound n = new NbtCompound();
        for (Map.Entry<String, String> en : m.entrySet()) {
            n.putString(en.getKey(), en.getValue());
        }
        return n;
    }

    private static void nbtToMap(NbtCompound n, Map<String, String> m) {
        m.clear();
        for (String k : n.getKeys()) {
            m.put(k, n.getString(k));
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.put("c", mapToNbt(c));
        nbt.put("e", mapToNbt(e));
        nbt.putBoolean("hasFlash", hasFlash);
        nbt.putString("addr", address);
        nbt.putString("pass", password);
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        if (nbt.contains("c", NbtElement.COMPOUND_TYPE)) {
            nbtToMap(nbt.getCompound("c"), c);
        }
        nbtToMap(nbt.getCompound("e"), e);
        hasFlash = nbt.getBoolean("hasFlash");
        address = nbt.getString("addr");
        password = nbt.getString("pass");
    }
}
