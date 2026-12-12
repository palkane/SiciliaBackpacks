package dev.sicilia.backpacks;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipePropertySet;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.scheduler.BukkitTask;

import static dev.sicilia.backpacks.Upgrade.*;
import static net.minecraft.world.item.ItemStack.isSameItemSameComponents;
import static org.bukkit.craftbukkit.inventory.CraftItemStack.*;

final class Station {
    private final BackpackGui gui;
    private final BackpackGui.Session session;
    private final Player player;
    private final ServerPlayer owner;
    private final BundleScroll wheel;
    private final Upgrade type;
    private final SimpleContainer bag;
    private final SimpleContainer controls = new SimpleContainer(10);
    private final Stove stove;
    private final int selected;
    private AbstractContainerMenu menu;
    private int top, header, row, result;
    private BukkitTask cooking;

    Station(BackpackGui gui, BackpackGui.Session session, Player player, BundleScroll wheel) {
        this.gui = gui;
        this.session = session;
        this.player = player;
        this.owner = ((CraftPlayer) player).getHandle();
        this.wheel = wheel;
        selected = session.panel().selected();
        var module = session.panel().modules.get(selected);
        type = of(module);
        stove = type.furnace() ? new Stove(owner.level(), type, module) : null;
        bag = new SimpleContainer(session.window().contents.size());
        for (int i = 0; i < bag.getContainerSize(); i++) bag.getItems().set(i, asNMSCopy(session.window().contents.get(i)));
        row = session.window().row();
    }

    boolean open(BackpacksPlugin plugin) {
        var opened = owner.openMenu(new SimpleMenuProvider((id, inv, user) -> {
            menu = create(id, inv);
            menu.checkReachable = false;
            top = menu.slots.size() - 36;
            header = top + 27;
            result = type == CRAFT ? 0 : top - 1;
            controls.setItem(0, asNMSCopy(BackpackGui.marker(Material.ARROW, "返回背包", false)));
            for (int i = 1; i < 9; i++) refreshControl(i);
            controls.setItem(9, asNMSCopy(BackpackGui.marker(Material.GRAY_STAINED_GLASS_PANE, null, false)));
            for (int i = 0; i < 9; i++) bind(header + i, locked(i));
            bindRows();
            if (scrollable()) wheel.begin(player, inventory(), this::scroll, top);
            return menu;
        }, Component.literal("随身" + type.title)));
        if (opened.isEmpty() || owner.containerMenu != menu) return false;
        if (stove != null) cooking = Bukkit.getScheduler().runTaskTimer(plugin, stove::advance, 1, 1);
        return true;
    }

    org.bukkit.inventory.Inventory inventory() {
        return menu == null ? null : menu.getBukkitView().getTopInventory();
    }

    private boolean scrollable() {
        return session.window().tier.storageRows() > 3;
    }

    private void refreshControl(int index) {
        var icon = gui.headerItem(session, index, false, scrollable());
        if (index == selected) icon.editMeta(meta -> meta.lore(List.of(net.kyori.adventure.text.Component.text("使用中"))));
        controls.setItem(index, asNMSCopy(icon));
    }

    private Slot locked(int index) {
        return new Slot(controls, index, 0, 0) {
            @Override public boolean mayPlace(ItemStack item) { return false; }
            @Override public boolean mayPickup(net.minecraft.world.entity.player.Player user) { return false; }
        };
    }

    private void bind(int raw, Slot slot) {
        slot.index = raw;
        menu.slots.set(raw, slot);
    }

    private void bindRows() {
        for (int i = 0; i < 27; i++) {
            int index = row * 9 + i;
            bind(top + i, index >= bag.getContainerSize() ? locked(9) : new Slot(bag, index, 0, 0) {
                @Override public boolean mayPlace(ItemStack item) { return acceptsItem(item); }
            });
        }
    }

    private void scroll(int step) {
        if (owner.containerMenu != menu || !gui.valid(player, session)) return;
        int next = Math.clamp(row + step, 0, session.window().tier.storageRows() - 3);
        if (row == next) return;
        session.moves().reset();
        menu.resetQuickCraft();
        row = next;
        bindRows();
        menu.broadcastChanges();
    }

    private boolean acceptsItem(ItemStack stack) {
        var item = asBukkitMirror(stack);
        return gui.refusal(item) == null && accepts(session.panel().modules, item);
    }

    private boolean canClear(List<Slot> slots) {
        if (!gui.valid(player, session)) return false;
        var copy = new SimpleContainer(bag.getContainerSize());
        for (int i = 0; i < bag.getContainerSize(); i++) copy.getItems().set(i, bag.getItem(i).copy());
        for (var slot : slots) if (slot.hasItem() && (!acceptsItem(slot.getItem())
                || !copy.addItem(slot.getItem().copy()).isEmpty())) return false;
        return true;
    }

    private AbstractContainerMenu create(int id, Inventory inv) {
        var access = ContainerLevelAccess.create(owner.level(), owner.blockPosition());
        return switch (type) {
            case CRAFT -> new CraftingMenu(id, inv, access) {
                @Override public PostPlaceAction handlePlacement(boolean max, boolean creative, RecipeHolder<?> recipe,
                                                                 ServerLevel level, Inventory ignored) {
                    if (!canClear(getInputGridSlots())) return PostPlaceAction.NOTHING;
                    return super.handlePlacement(max, false, recipe, level, new RecipeStorage(Station.this.owner, bag));
                }
            };
            case CUTTER -> new StonecutterMenu(id, inv, access);
            case ANVIL -> new AnvilMenu(id, inv);
            default -> new AbstractFurnaceMenu(
                    type == BLAST ? MenuType.BLAST_FURNACE : type == SMOKE ? MenuType.SMOKER : MenuType.FURNACE,
                    type == BLAST ? RecipePropertySet.BLAST_FURNACE_INPUT : type == SMOKE ? RecipePropertySet.SMOKER_INPUT : RecipePropertySet.FURNACE_INPUT,
                    type == BLAST ? RecipeBookType.BLAST_FURNACE : type == SMOKE ? RecipeBookType.SMOKER : RecipeBookType.FURNACE,
                    id, inv, stove.slots, stove.data) {
                @Override public PostPlaceAction handlePlacement(boolean max, boolean creative, RecipeHolder<?> recipe,
                                                                 ServerLevel level, Inventory ignored) {
                    if (getSlot(2).hasItem() || !canClear(List.of(getSlot(0)))) return PostPlaceAction.NOTHING;
                    return super.handlePlacement(max, false, recipe, level, new RecipeStorage(owner, bag));
                }
                {
                    var output = new Slot(stove.slots, 2, 116, 35) {
                        @Override public boolean mayPlace(ItemStack item) { return false; }
                        @Override public void onTake(net.minecraft.world.entity.player.Player user, ItemStack item) {
                            stove.reward(Station.this.player);
                            super.onTake(user, item);
                        }
                    };
                    output.index = 2;
                    slots.set(2, output);
                }
            };
        };
    }

    void click(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        var click = event.getClick();
        var previous = session.moves().consume(raw);
        if (event.isCancelled() || owner.containerMenu != menu || !gui.valid(player, session)
                || click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND || click == ClickType.MIDDLE
                || click == ClickType.CREATIVE || click == ClickType.UNKNOWN) {
            event.setCancelled(true);
            return;
        }
        wheel.afterClick(player, event);
        if (raw < 0) return;
        if (raw >= header) {
            event.setCancelled(true);
            int key = raw - header;
            if (key == 0 && (click == ClickType.LEFT || click == ClickType.RIGHT)) gui.back(player, this, -1);
            else if (BundleScroll.control(key) && click == ClickType.LEFT && scrollable()) scroll(key == BagWindow.UP ? -1 : 1);
            else if (key > 0 && key < session.panel().modules.size() && key != selected) {
                if (click == ClickType.RIGHT && menu.getCarried().isEmpty()
                        && !QuickMoves.empty(session.panel().modules.get(key))) gui.back(player, this, key);
                else if (click == ClickType.LEFT) {
                    session.panel().slot(player, event, key);
                    refreshControl(key);
                }
            }
            return;
        }
        var slot = menu.getSlot(raw);
        if (slot.container == controls) {
            event.setCancelled(true);
            return;
        }
        if (click == ClickType.DOUBLE_CLICK) {
            event.setCancelled(true);
            if (!slot.hasItem()) collect();
        } else if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            event.setCancelled(true);
            if (slot.hasItem()) {
                if (click == ClickType.SHIFT_LEFT && menu.getCarried().isEmpty()) session.moves().remember(raw, asBukkitMirror(slot.getItem()));
                if (raw < top) withdraw(raw);
                else deposit(slot.getContainerSlot());
            } else if (click == ClickType.SHIFT_LEFT && previous != null && menu.getCarried().isEmpty()) {
                var sample = asNMSCopy(previous);
                if (raw >= top) {
                    for (int i = 0; i < bag.getContainerSize(); i++) if (isSameItemSameComponents(sample, bag.getItem(i))) deposit(i);
                } else if (raw != result) {
                    for (int i = 0; i < top; i++) if (i != result && isSameItemSameComponents(sample, menu.getSlot(i).getItem())) withdraw(i);
                }
            }
        } else if (!menu.getCarried().isEmpty() && (raw >= top && !acceptsItem(menu.getCarried())
                || raw < top && stove != null && gui.refusal(event.getCursor()) != null)) {
            event.setCancelled(true);
        }
    }

    void drag(InventoryDragEvent e) {
        session.moves().reset();
        wheel.afterDrag(player);
        var item = asNMSCopy(e.getOldCursor());
        if (!gui.valid(player, session) || e.getRawSlots().stream().anyMatch(raw -> raw < 0 || raw >= header
                || !menu.getSlot(raw).mayPlace(item) || stove != null && gui.refusal(e.getOldCursor()) != null)) e.setCancelled(true);
    }

    private void collect() {
        var cursor = menu.getCarried();
        if (cursor.isEmpty()) return;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < bag.getContainerSize() + top; i++) {
                int room = cursor.getMaxStackSize() - cursor.getCount();
                if (room <= 0) return;
                var stack = i < top ? menu.getSlot(i).getItem() : bag.getItem(i - top);
                if (i == result || !isSameItemSameComponents(stack, cursor) || pass == 0 && stack.getCount() >= stack.getMaxStackSize()) continue;
                var taken = i < top ? menu.getSlot(i).safeTake(room, room, owner) : bag.removeItem(i - top, room);
                cursor.grow(taken.getCount());
            }
        }
        menu.broadcastCarriedItem();
    }

    private void deposit(int index) {
        var item = bag.getItem(index);
        if (item.isEmpty()) return;
        int first = type == CRAFT ? 1 : 0;
        int end = type == CRAFT ? top : result;
        if (stove != null) {
            if (gui.refusal(asBukkitMirror(item)) != null) return;
            first = stove.cooks(item) ? 0 : 1;
            end = first + 1;
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int i = first; i < end; i++) {
                var slot = menu.getSlot(i);
                if (slot.hasItem() != (pass == 0) || !slot.mayPlace(item)) continue;
                int before = item.getCount();
                slot.safeInsert(item);
                if (item.getCount() != before) return;
            }
        }
    }

    private void withdraw(int raw) {
        var slot = menu.getSlot(raw);
        var initial = slot.getItem().copy();
        for (int n = 0; n < 64 && owner.containerMenu == menu; n++) {
            var item = slot.getItem();
            if (item.isEmpty() || !isSameItemSameComponents(item, initial) || !acceptsItem(item)) return;
            int needed = item.getCount();
            for (var stack : bag.getItems()) {
                if (stack.isEmpty()) needed -= item.getMaxStackSize();
                else if (isSameItemSameComponents(stack, item)) needed -= stack.getMaxStackSize() - stack.getCount();
                if (needed <= 0) break;
            }
            if (needed > 0 && raw == result) return;
            int count = item.getCount() - Math.max(0, needed);
            if (count <= 0) return;
            var taken = slot.safeTake(count, count, owner);
            if (taken.isEmpty()) return;
            returnItem(taken);
            if (raw != result || stove != null) return;
        }
    }

    private void returnItem(ItemStack item) {
        if (item.isEmpty()) return;
        var left = acceptsItem(item) ? bag.addItem(item) : item;
        if (!left.isEmpty()) session.panel().returned.add(asBukkitCopy(left));
    }

    void finish() {
        if (cooking != null) cooking.cancel();
        if (stove != null) {
            try {
                stove.save();
            } catch (RuntimeException ex) {
                var module = session.panel().modules.get(selected);
                module.editPersistentDataContainer(p -> {
                    for (String name : List.of("stove", "heat", "duration", "progress", "clock", "reward")) p.remove(key(name));
                });
                for (int i = 0; i < 3; i++) returnItem(stove.slots.getItem(i));
                Bukkit.getLogger().log(java.util.logging.Level.SEVERE, "炉具写回失败，退回物品：" + player.getName(), ex);
            }
        }
        else for (int i = 0; i < top; i++) {
            if (i == result) continue;
            var slot = menu.getSlot(i);
            returnItem(slot.container.removeItemNoUpdate(slot.getContainerSlot()));
        }
        returnItem(menu.getCarried());
        menu.setCarried(ItemStack.EMPTY);
        for (int i = 0; i < bag.getContainerSize(); i++) {
            var stack = bag.getItem(i);
            session.window().contents.set(i, stack.isEmpty() ? null : asBukkitCopy(stack));
        }
    }
}
