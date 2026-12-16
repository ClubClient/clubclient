package com.club.mixin;

import com.club.config.ClubConfig;
import com.club.tooltip.ShulkerTooltipData;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipData;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.collection.DefaultedList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.Optional;

/** Add a slot preview without stripping names, prices, lore or third-party tooltip data. */
@Mixin(ItemStack.class)
public class MixinItemStackShulkerTooltip {
    @ModifyReturnValue(method = "getTooltipData", at = @At("RETURN"))
    private Optional<TooltipData> club$shulkerGrid(Optional<TooltipData> original) {
        if (original.isPresent()) return original;   // a real bundle already carries its data — leave it
        List<ItemStack> items = club$gridItems();
        return items == null ? original : Optional.of(new ShulkerTooltipData(items));
    }

    @ModifyReturnValue(method = "getTooltip", at = @At("RETURN"))
    private List<Text> club$removeDuplicateContents(List<Text> lines) {
        ItemStack stack = (ItemStack) (Object) this;
        if (ClubConfig.get().shulkerTooltip && stack.getItem() instanceof net.minecraft.item.BlockItem block
                && block.getBlock() instanceof net.minecraft.block.ShulkerBoxBlock) {
            ContainerComponent container = stack.get(DataComponentTypes.CONTAINER);
            if (container == null || container.streamNonEmpty().findAny().isEmpty()) {
                var out = new java.util.ArrayList<>(lines);
                out.add(Text.literal(container == null ? "Contents unavailable" : "No visible contents")
                        .formatted(net.minecraft.util.Formatting.GRAY));
                return out;
            }
        }
        if (lines.size() < 2 || !ClubConfig.get().shulkerTooltip || !stack.contains(DataComponentTypes.CONTAINER)
                || !(stack.getTooltipData().orElse(null) instanceof ShulkerTooltipData)) return lines;
        var result = new java.util.ArrayList<>(lines);
        result.subList(1, result.size()).removeIf(line -> line.getSiblings().isEmpty()
                && line.getContent() instanceof TranslatableTextContent text && switch (text.getKey()) {
                    case "item.container.item_count", "item.container.more_items",
                         "container.shulkerBox.itemCount", "container.shulkerBox.more" -> true;
                    default -> false;
                });
        return result;
    }

    @org.spongepowered.asm.mixin.Unique
    private List<ItemStack> club$gridItems() {
        if (!ClubConfig.get().shulkerTooltip) return null;
        ItemStack stack = (ItemStack) (Object) this;
        if (!(stack.getItem() instanceof net.minecraft.item.BlockItem block)
                || !(block.getBlock() instanceof net.minecraft.block.ShulkerBoxBlock)) return null;
        ContainerComponent container = stack.get(DataComponentTypes.CONTAINER);
        if (container == null || container.streamNonEmpty().findAny().isEmpty()) return null;
        DefaultedList<ItemStack> items = DefaultedList.ofSize(27, ItemStack.EMPTY);
        container.copyTo(items);
        return items;
    }
}
