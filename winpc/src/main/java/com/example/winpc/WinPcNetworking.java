package com.example.winpc;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Map;

public class WinPcNetworking {
    public static final Identifier OPEN = new Identifier(WinPcMod.MOD_ID, "open_desktop");
    public static final Identifier DISK_OP = new Identifier(WinPcMod.MOD_ID, "disk_op");
    public static final Identifier NET_OP = new Identifier(WinPcMod.MOD_ID, "net_op");
    public static final Identifier NET_REPLY = new Identifier(WinPcMod.MOD_ID, "net_reply");

    public static void registerServer() {
        ServerPlayNetworking.registerGlobalReceiver(DISK_OP, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            String op = buf.readString(16);
            char drive = (char) buf.readByte();
            String path = buf.readString(128);
            String content = buf.readString(5000);
            server.execute(() -> {
                if (player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 100) {
                    return;
                }
                if (player.getServerWorld().getBlockEntity(pos) instanceof SystemUnitBlockEntity su) {
                    su.applyOp(op, drive, path, content);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(NET_OP, (server, player, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            String op = buf.readString(32);
            String a = buf.readString(200);
            String b = buf.readString(200);
            String c = buf.readString(5000);
            server.execute(() -> handleNet(server, player, pos, op, a, b, c));
        });
    }

    public static void sendOpen(ServerPlayerEntity player, BlockPos unit, SystemUnitBlockEntity su) {
        NetState ns = NetState.get(player.getServer());
        String addr = su.ensureAddress(ns);
        int got = su.mergeStolen(ns.takeStolen(addr));
        NbtCompound data;
        if (su.hasPassword()) {
            data = new NbtCompound();
            data.putBoolean("locked", true);
        } else {
            data = su.toClientNbt();
            data.putString("addr", addr);
        }
        data.putInt("stolen", got);
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(unit);
        buf.writeNbt(data);
        ServerPlayNetworking.send(player, OPEN, buf);
    }

    private static void reply(ServerPlayerEntity player, String type, NbtCompound data) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(type);
        buf.writeNbt(data);
        ServerPlayNetworking.send(player, NET_REPLY, buf);
    }

    private static BlockPos findPrinter(World world, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos np = pos.offset(d);
            if (world.getBlockState(np).isOf(WinPcMod.PRINTER)) {
                return np;
            }
        }
        return null;
    }

    private static boolean takePaper(ServerPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack st = inv.getStack(i);
            if (st.isOf(Items.PAPER)) {
                st.decrement(1);
                return true;
            }
        }
        return false;
    }

    private static ItemStack makeBook(ServerPlayerEntity player, String title, String text) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        NbtCompound tag = book.getOrCreateNbt();
        tag.putString("title", title.isEmpty() ? "Документ" : title);
        tag.putString("author", player.getName().getString());
        NbtList pages = new NbtList();
        for (int i = 0; i < text.length() && pages.size() < 50; i += 250) {
            String part = text.substring(i, Math.min(text.length(), i + 250));
            pages.add(NbtString.of(Text.Serializer.toJson(Text.literal(part))));
        }
        tag.put("pages", pages);
        return book;
    }

    private static String clip(String s, int n) {
        return s.length() > n ? s.substring(0, n) : s;
    }

    private static void handleNet(MinecraftServer server, ServerPlayerEntity player, BlockPos pos,
                                  String op, String a, String b, String c) {
        if (player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 100) {
            return;
        }
        if (!(player.getServerWorld().getBlockEntity(pos) instanceof SystemUnitBlockEntity su)) {
            return;
        }
        NetState ns = NetState.get(server);
        String addr = su.ensureAddress(ns);
        NbtCompound out = new NbtCompound();

        switch (op) {
            case "msg" -> {
                if (!ns.addresses.contains(a)) {
                    out.putString("text", "Адрес не найден: " + a);
                } else if (a.equals(addr)) {
                    out.putString("text", "Нельзя отправить сообщение самому себе.");
                } else {
                    ns.addMessage(a, addr + "|" + clip(b, 200));
                    ns.addMessage(addr, "Вы → " + a + "|" + clip(b, 200));
                    out.putString("text", "Сообщение отправлено на " + a);
                }
                reply(player, "msg", out);
            }
            case "inbox" -> {
                NbtList l = new NbtList();
                for (String m : ns.getInbox(addr)) {
                    l.add(NbtString.of(m));
                }
                out.put("list", l);
                reply(player, "inbox", out);
            }
            case "sites" -> {
                NbtList l = new NbtList();
                for (Map.Entry<String, NetState.Site> en : NetState.BUILTIN.entrySet()) {
                    l.add(NbtString.of(en.getKey() + "|" + en.getValue().title));
                }
                for (Map.Entry<String, NetState.Site> en : ns.sites.entrySet()) {
                    l.add(NbtString.of(en.getKey() + "|" + en.getValue().title));
                }
                out.put("list", l);
                reply(player, "sites", out);
            }
            case "site_get" -> {
                NetState.Site s = ns.findSite(a);
                out.putString("domain", a);
                out.putBoolean("found", s != null);
                if (s != null) {
                    out.putString("title", s.title);
                    out.putString("page", s.page);
                    out.putBoolean("mine", s.owner.equals(addr));
                    NbtList l = new NbtList();
                    for (String name : s.files.keySet()) {
                        l.add(NbtString.of(name));
                    }
                    out.put("files", l);
                }
                reply(player, "site", out);
            }
            case "site_save" -> {
                String domain = a.toLowerCase();
                boolean ok = false;
                String text;
                if (!domain.matches("[a-z0-9-]{2,20}\\.net")) {
                    text = "Недопустимый адрес сайта.";
                } else if (NetState.BUILTIN.containsKey(domain)) {
                    text = "Этот адрес занят.";
                } else {
                    NetState.Site s = ns.sites.get(domain);
                    if (s != null && !s.owner.equals(addr)) {
                        text = "Адрес занят другим владельцем.";
                    } else if (s == null && ns.sites.size() >= 60) {
                        text = "В сети слишком много сайтов.";
                    } else {
                        if (s == null) {
                            s = new NetState.Site();
                            s.owner = addr;
                            ns.sites.put(domain, s);
                        }
                        s.title = clip(b, 40);
                        s.page = clip(c, 600);
                        ns.markDirty();
                        ok = true;
                        text = "Сайт опубликован: " + domain;
                    }
                }
                out.putBoolean("ok", ok);
                out.putString("text", text);
                out.putString("domain", domain);
                reply(player, "siteres", out);
            }
            case "site_upload" -> {
                NetState.Site s = ns.sites.get(a);
                String text;
                if (s == null || !s.owner.equals(addr)) {
                    text = "Загрузка невозможна: это не ваш сайт или сайт не найден.";
                } else if (b.isEmpty() || b.length() > 40 || b.contains("/") || b.contains("\\")) {
                    text = "Недопустимое имя файла.";
                } else if (c.length() > 4000) {
                    text = "Файл слишком большой.";
                } else if (!s.files.containsKey(b) && s.files.size() >= 8) {
                    text = "На сайте не может быть больше 8 файлов.";
                } else {
                    s.files.put(b, c);
                    ns.markDirty();
                    text = "Файл " + b + " загружен на " + a;
                }
                out.putString("text", text);
                reply(player, "upload", out);
            }
            case "site_file" -> {
                NetState.Site s = ns.findSite(a);
                String content = s == null ? null : s.files.get(b);
                out.putBoolean("ok", content != null);
                if (content != null) {
                    out.putString("name", b);
                    out.putString("content", content);
                } else {
                    out.putString("text", "Файл не найден.");
                }
                reply(player, "file", out);
            }
            case "login" -> {
                if (su.checkPassword(a)) {
                    NbtCompound d = su.toClientNbt();
                    d.putString("addr", addr);
                    d.putBoolean("ok", true);
                    reply(player, "login", d);
                } else {
                    out.putBoolean("ok", false);
                    reply(player, "login", out);
                }
            }
            case "set_pass" -> {
                su.setPassword(clip(a, 20));
                out.putString("text", a.isEmpty() ? "Пароль удалён." : "Пароль установлен.");
                reply(player, "pass", out);
            }
            case "print" -> {
                String text;
                BlockPos printer = findPrinter(player.getServerWorld(), pos);
                if (printer == null) {
                    text = "Принтер не подключён (поставьте его вплотную к системному блоку).";
                } else if (c.trim().isEmpty()) {
                    text = "Нечего печатать.";
                } else if (!takePaper(player)) {
                    text = "Нужна бумага в инвентаре.";
                } else {
                    player.getInventory().offerOrDrop(makeBook(player, clip(a, 30), c));
                    player.getServerWorld().playSound(null, printer, SoundEvents.BLOCK_PISTON_CONTRACT,
                            SoundCategory.BLOCKS, 0.6f, 1.5f);
                    text = "Напечатано: книга \"" + clip(a, 30) + "\"";
                }
                out.putString("text", text);
                reply(player, "print", out);
            }
            case "virus_a" -> su.wipeAll();
            case "virus_b" -> {
                if (ns.addresses.contains(a) && !a.equals(addr)) {
                    ns.deliver(a, addr, su.copyFiles());
                }
            }
            default -> { }
        }
    }
}
