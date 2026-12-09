package com.amirab.grevive.mixin;

import com.amirab.grevive.GReviveMod;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mixin(Team.class)
public class InGameHudMixin {
    private static final Pattern MONEY_VALUE_PATTERN = Pattern.compile("(\\d[\\d,]*)\\s*\\$|\\$\\s*(\\d[\\d,]*)");

    @Inject(
            method = "decorateName(Lnet/minecraft/scoreboard/AbstractTeam;Lnet/minecraft/text/Text;)Lnet/minecraft/text/MutableText;",
            at = @At("RETURN"),
            cancellable = true
    )
    private static void grevive$modifySidebarBalance(AbstractTeam team, Text name, CallbackInfoReturnable<MutableText> cir) {
        int bonus = GReviveMod.getSessionBalance();
        if (bonus <= 0) {
            return;
        }

        MutableText decorated = cir.getReturnValue();
        if (decorated == null) {
            return;
        }

        String raw = decorated.getString();
        Matcher matcher = MONEY_VALUE_PATTERN.matcher(raw);
        if (!matcher.find()) {
            return;
        }

        boolean dollarAfter = matcher.group(1) != null;
        String numStr = dollarAfter ? matcher.group(1) : matcher.group(2);
        boolean hasCommas = numStr.contains(",");

        try {
            long currentVal = Long.parseLong(numStr.replace(",", ""));
            long updatedVal = currentVal + bonus;
            String formattedNum = hasCommas
                    ? NumberFormat.getNumberInstance(Locale.US).format(updatedVal)
                    : String.valueOf(updatedVal);

            String replacement = dollarAfter ? (formattedNum + "$") : ("$" + formattedNum);
            cir.setReturnValue(rebuildPreservingStyles(decorated, matcher.start(), matcher.end(), replacement));
        } catch (NumberFormatException ignored) {
        }
    }

    private static MutableText rebuildPreservingStyles(Text root, int replaceStart, int replaceEnd, String replacement) {
        MutableText result = Text.empty();
        final int[] index = {0};
        final boolean[] inserted = {false};

        root.visit((Style style, String part) -> {
            int partStart = index[0];
            int partEnd = partStart + part.length();
            index[0] = partEnd;

            if (partEnd <= replaceStart || partStart >= replaceEnd) {
                result.append(Text.literal(part).setStyle(style));
            } else {
                if (partStart < replaceStart) {
                    result.append(Text.literal(part.substring(0, replaceStart - partStart)).setStyle(style));
                }
                if (!inserted[0]) {
                    result.append(Text.literal(replacement).setStyle(style));
                    inserted[0] = true;
                }
                if (partEnd > replaceEnd) {
                    result.append(Text.literal(part.substring(replaceEnd - partStart)).setStyle(style));
                }
            }
            return Optional.empty();
        }, Style.EMPTY);

        return result;
    }
}
