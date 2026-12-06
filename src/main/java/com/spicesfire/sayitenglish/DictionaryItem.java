package com.spicesfire.sayitenglish;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
//? if >=1.21.2 {
import net.minecraft.world.InteractionResult;
//?} else {
/*import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
*///?}

/** The Pocket Dictionary: right click opens the list of words you have learned (client screen). */
public class DictionaryItem extends Item {
	/** Set by the client; does nothing on a dedicated server. */
	public static Runnable openScreen = () -> {
	};

	public DictionaryItem(Properties properties) {
		super(properties);
	}

	@Override
	//? if >=1.21.2 {
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			openScreen.run();
		}
		return InteractionResult.SUCCESS;
	}
	//?} else {
	/*public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			openScreen.run();
		}
		return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
	}
	*///?}
}
