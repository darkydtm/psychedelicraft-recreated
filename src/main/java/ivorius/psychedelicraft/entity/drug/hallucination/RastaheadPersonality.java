package ivorius.psychedelicraft.entity.drug.hallucination;
/*
 *  Copyright (c) 2014, Lukas Tenbrink.
 *  * http://lukas.axxim.net
 */

import net.minecraft.text.Text;
import net.minecraft.util.math.random.Random;

import java.util.function.Consumer;

public class RastaheadPersonality implements Personality {
	private static final String[][] RANDOM_STATEMENTS = {
		{"dialogue.psychedelicraft.reggie.wondering", "dialogue.psychedelicraft.reggie.forgot_what_to_say"},
		{"dialogue.psychedelicraft.reggie.another_joint"},
		{
			"dialogue.psychedelicraft.reggie.dude_drawn_out",
			"dialogue.psychedelicraft.reggie.dude_long",
			"dialogue.psychedelicraft.reggie.dude_longer",
			"dialogue.psychedelicraft.reggie.yo_dudeliodude"
		},
		{"dialogue.psychedelicraft.reggie.woah", "dialogue.psychedelicraft.reggie.rad"},
		{"dialogue.psychedelicraft.reggie.goes_with_this", "dialogue.psychedelicraft.reggie.dirt"},
		{
			"dialogue.psychedelicraft.reggie.hear_me_out",
			"dialogue.psychedelicraft.reggie.just_this_once",
			"dialogue.psychedelicraft.reggie.come_on"
		},
		{"dialogue.psychedelicraft.reggie.so_high", "dialogue.psychedelicraft.reggie.fly"},
		{"dialogue.psychedelicraft.reggie.ghost_noise", "dialogue.psychedelicraft.reggie.spooky_head"},
		{"dialogue.psychedelicraft.reggie.creeper"},
		{"dialogue.psychedelicraft.reggie.behind_you"},
		{"dialogue.psychedelicraft.reggie.get_him"},
		{"dialogue.psychedelicraft.reggie.laughter"},
		{
			"dialogue.psychedelicraft.reggie.mind_open",
			"dialogue.psychedelicraft.reggie.can_of_beans",
			"dialogue.psychedelicraft.reggie.can_opener",
			"dialogue.psychedelicraft.reggie.opened_mind",
			"dialogue.psychedelicraft.reggie.opened_can"
		},
		{"dialogue.psychedelicraft.reggie.eat_my_beans"},
		{"dialogue.psychedelicraft.reggie.a_little_bit_sus"},
		{"dialogue.psychedelicraft.reggie.all_natural"}
	};

	private static final String[][] RESPONSES_TO_PLAYER = {
		{"dialogue.psychedelicraft.reggie.youre_so_right"},
		{"dialogue.psychedelicraft.reggie.hes_so_right"},
		{"dialogue.psychedelicraft.reggie.yes"},
		{"dialogue.psychedelicraft.reggie.great_idea"},
		{"dialogue.psychedelicraft.reggie.long_woah", "dialogue.psychedelicraft.reggie.like_dude", "dialogue.psychedelicraft.reggie.genie"},
		{"dialogue.psychedelicraft.reggie.woah_reply"},
		{"dialogue.psychedelicraft.reggie.mind_open"}
	};

	private static final String[][] RESPONSES_OTHER = {
		{"dialogue.psychedelicraft.reggie.hes_so_right"},
		{"dialogue.psychedelicraft.reggie.i_like_this_guy"},
		{"dialogue.psychedelicraft.reggie.a_little_sus"}
	};

    @Override
    public Text getName(Random random) {
        return Text.literal("Reggie");
    }

    @Override
    public void supplyMessage(Random random, Consumer<Text> responseSender) {
        for (String line : RANDOM_STATEMENTS[random.nextInt(RANDOM_STATEMENTS.length)]) {
			responseSender.accept(Text.translatable(line));
        }
    }

    @Override
    public void onMessageReceived(String sender, Text message, Random random, boolean fromPlayer, Consumer<Text> responseSender) {
        if (random.nextFloat() < 0.4f) {
            if (fromPlayer) {
                for (String response : RESPONSES_TO_PLAYER[random.nextInt(RESPONSES_TO_PLAYER.length)]) {
					responseSender.accept(Text.translatable(response));
                }

            } else {
                for (String response : RESPONSES_OTHER[random.nextInt(RESPONSES_OTHER.length)]) {
					responseSender.accept(Text.translatable(response));
                }
            }
        }
    }
}
