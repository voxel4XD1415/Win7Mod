package com.example.winpc;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/** Игровая сеть мира: адреса компьютеров, сообщения, сайты и украденные файлы. */
public class NetState extends PersistentState {
    public static class Site {
        public String owner = "";
        public String title = "";
        public String page = "";
        public final Map<String, String> files = new TreeMap<>();
    }

    public static final Map<String, Site> BUILTIN = new TreeMap<>();

    static {
        BUILTIN.put("home.net", builtin("Главная страница",
                "Добро пожаловать во внутреннюю сеть!\nСверху можно ввести адрес сайта или создать свой. Ниже список всех сайтов."));
        Site soft = builtin("Программы",
                "Бесплатные программы. Скачайте файл и запустите его двойным щелчком в окне Компьютер или командой run в cmd.");
        soft.files.put("antivirus.exe", "#ANTIVIRUS");
        soft.files.put("readme.txt", "Это тестовый файл с сайта soft.net.");
        BUILTIN.put("soft.net", soft);
        Site dark = builtin("Тёмная сеть",
                "Осторожно! Файлы отсюда могут навредить вашему компьютеру.");
        dark.files.put("virus_a.exe", "#VIRUS_A");
        BUILTIN.put("darknet.net", dark);
    }

    private static Site builtin(String title, String page) {
        Site s = new Site();
        s.owner = "system";
        s.title = title;
        s.page = page;
        return s;
    }

    public final Map<String, Site> sites = new TreeMap<>();
    public final Map<String, List<String>> inbox = new HashMap<>();
    public final Map<String, Map<String, String>> stolen = new HashMap<>();
    public final Set<String> addresses = new HashSet<>();

    public static NetState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(NetState::fromNbt, NetState::new, "winpc_net");
    }

    public Site findSite(String domain) {
        Site s = BUILTIN.get(domain);
        return s != null ? s : sites.get(domain);
    }

    public String newAddress() {
        Random r = new Random();
        String a;
        do {
            a = "192.168." + r.nextInt(255) + "." + (1 + r.nextInt(254));
        } while (addresses.contains(a));
        addresses.add(a);
        markDirty();
        return a;
    }

    public void addMessage(String to, String msg) {
        List<String> l = inbox.computeIfAbsent(to, k -> new ArrayList<>());
        if (l.size() >= 30) {
            l.remove(0);
        }
        l.add(msg);
        markDirty();
    }

    public List<String> getInbox(String addr) {
        List<String> l = inbox.get(addr);
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }

    public List<String> takeInbox(String addr) {
        List<String> l = inbox.remove(addr);
        markDirty();
        return l == null ? new ArrayList<>() : l;
    }

    public void deliver(String creator, String victim, Map<String, String> files) {
        Map<String, String> m = stolen.computeIfAbsent(creator, k -> new TreeMap<>());
        for (Map.Entry<String, String> e : files.entrySet()) {
            if (m.size() >= 64) {
                break;
            }
            m.put("Украдено/" + victim + "/" + e.getKey(), e.getValue());
        }
        markDirty();
    }

    public Map<String, String> takeStolen(String addr) {
        Map<String, String> m = stolen.remove(addr);
        markDirty();
        return m == null ? new TreeMap<>() : m;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtCompound sc = new NbtCompound();
        for (Map.Entry<String, Site> en : sites.entrySet()) {
            Site s = en.getValue();
            NbtCompound n = new NbtCompound();
            n.putString("owner", s.owner);
            n.putString("title", s.title);
            n.putString("page", s.page);
            NbtCompound f = new NbtCompound();
            for (Map.Entry<String, String> fe : s.files.entrySet()) {
                f.putString(fe.getKey(), fe.getValue());
            }
            n.put("files", f);
            sc.put(en.getKey(), n);
        }
        nbt.put("sites", sc);

        NbtCompound ib = new NbtCompound();
        for (Map.Entry<String, List<String>> en : inbox.entrySet()) {
            NbtList l = new NbtList();
            for (String m : en.getValue()) {
                l.add(NbtString.of(m));
            }
            ib.put(en.getKey(), l);
        }
        nbt.put("inbox", ib);

        NbtCompound st = new NbtCompound();
        for (Map.Entry<String, Map<String, String>> en : stolen.entrySet()) {
            NbtCompound f = new NbtCompound();
            for (Map.Entry<String, String> fe : en.getValue().entrySet()) {
                f.putString(fe.getKey(), fe.getValue());
            }
            st.put(en.getKey(), f);
        }
        nbt.put("stolen", st);

        NbtList ad = new NbtList();
        for (String a : addresses) {
            ad.add(NbtString.of(a));
        }
        nbt.put("addresses", ad);
        return nbt;
    }

    public static NetState fromNbt(NbtCompound nbt) {
        NetState ns = new NetState();
        NbtCompound sc = nbt.getCompound("sites");
        for (String d : sc.getKeys()) {
            NbtCompound n = sc.getCompound(d);
            Site s = new Site();
            s.owner = n.getString("owner");
            s.title = n.getString("title");
            s.page = n.getString("page");
            NbtCompound f = n.getCompound("files");
            for (String k : f.getKeys()) {
                s.files.put(k, f.getString(k));
            }
            ns.sites.put(d, s);
        }
        NbtCompound ib = nbt.getCompound("inbox");
        for (String a : ib.getKeys()) {
            NbtList l = ib.getList(a, NbtElement.STRING_TYPE);
            List<String> list = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) {
                list.add(l.getString(i));
            }
            ns.inbox.put(a, list);
        }
        NbtCompound st = nbt.getCompound("stolen");
        for (String a : st.getKeys()) {
            NbtCompound f = st.getCompound(a);
            Map<String, String> m = new TreeMap<>();
            for (String k : f.getKeys()) {
                m.put(k, f.getString(k));
            }
            ns.stolen.put(a, m);
        }
        NbtList ad = nbt.getList("addresses", NbtElement.STRING_TYPE);
        for (int i = 0; i < ad.size(); i++) {
            ns.addresses.add(ad.getString(i));
        }
        return ns;
    }
}
