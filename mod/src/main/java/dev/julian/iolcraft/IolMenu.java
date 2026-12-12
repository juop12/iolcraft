package dev.julian.iolcraft;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/**
 * A server-side 9x3 chest menu whose items are buttons. Nothing can be taken or moved: every click is
 * cancelled and, if the slot has an action, the action runs. The vanilla client just shows a chest.
 */
public class IolMenu extends ChestMenu {
	public static final int SIZE = 27;
	private final SimpleContainer box;
	private final Map<Integer, Runnable> actions = new HashMap<>();

	private IolMenu(int id, Inventory inventory, SimpleContainer box) {
		super(MenuType.GENERIC_9x3, id, inventory, box, 3);
		this.box = box;
	}

	/** Opens a new menu for the player; returns it (or null if it could not open). */
	public static IolMenu open(ServerPlayer player, String title) {
		IolMenu[] created = new IolMenu[1];
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> {
			created[0] = new IolMenu(id, inventory, new SimpleContainer(SIZE));
			return created[0];
		}, Component.literal(title)));
		return created[0];
	}

	public boolean isOpenFor(ServerPlayer player) {
		return player.containerMenu == this;
	}

	public void clear() {
		box.clearContent();
		actions.clear();
	}

	public void set(int slot, ItemStack stack, Runnable action) {
		box.setItem(slot, stack);
		if (action != null) {
			actions.put(slot, action);
		} else {
			actions.remove(slot);
		}
	}

	public void loading(String text) {
		clear();
		set(13, button(Items.CLOCK, text, ChatFormatting.YELLOW, List.of()), null);
	}

	public static ItemStack button(Item item, String name, ChatFormatting color, List<Component> lore) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(color));
		if (!lore.isEmpty()) {
			stack.set(DataComponents.LORE, new ItemLore(lore));
		}
		return stack;
	}

	@Override
	public void clicked(int slot, int button, ContainerInput input, Player player) {
		// Cancel every vanilla move; run our action instead (only for a plain left/right click).
		setCarried(ItemStack.EMPTY);
		Runnable action = slot >= 0 && slot < SIZE && input == ContainerInput.PICKUP ? actions.get(slot) : null;
		if (action != null) {
			action.run();
		}
		sendAllDataToRemote();
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}
}
