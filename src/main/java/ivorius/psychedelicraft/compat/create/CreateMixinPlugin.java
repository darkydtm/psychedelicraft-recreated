package ivorius.psychedelicraft.compat.create;

import java.util.List;
import java.util.Set;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public class CreateMixinPlugin implements IMixinConfigPlugin {
	public static boolean isForgeCreate() {
		FabricLoader loader = FabricLoader.getInstance();
		return loader.isModLoaded("forge")
				&& loader.getMappingResolver().getCurrentRuntimeNamespace().equals("srg")
				&& hasCreateVersion("6.0.8");
	}

	public static boolean isFabricCreate() {
		FabricLoader loader = FabricLoader.getInstance();
		String namespace = loader.getMappingResolver().getCurrentRuntimeNamespace();
		return !loader.isModLoaded("forge") && (namespace.equals("intermediary") || namespace.equals("named"))
				&& hasCreateVersion("6.0.8.1+build.1744-mc1.20.1");
	}

	private static boolean hasCreateVersion(String version) {
		return FabricLoader.getInstance().getModContainer("create")
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals(version))
				.orElse(false);
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (mixinClassName.startsWith("ivorius.psychedelicraft.mixin.create.forge.")) {
			return isForgeCreate();
		}
		if (mixinClassName.equals("ivorius.psychedelicraft.mixin.create.fabric.MixinHarvesterMovementBehaviour")) {
			return isFabricCreate();
		}
		return isForgeCreate() || isFabricCreate();
	}

	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
