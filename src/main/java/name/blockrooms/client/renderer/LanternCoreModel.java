package name.blockrooms.client.renderer;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.NeoForgeRenderTypes;
import org.joml.Matrix4fc;

import java.util.List;

public record LanternCoreModel(Identifier model) implements ItemModel.Unbaked {
    public static final MapCodec<LanternCoreModel> CODEC = Identifier.CODEC.fieldOf("model")
            .xmap(LanternCoreModel::new, LanternCoreModel::model);

    @Override
    public MapCodec<LanternCoreModel> type() {
        return CODEC;
    }

    @Override
    public void resolveDependencies(ResolvableModel.Resolver resolver) {
        resolver.markDependency(model);
    }

    @Override
    public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
        var baker = context.blockModelBaker();
        var resolved = baker.getModel(model);
        var textures = resolved.getTopTextureSlots();
        var properties = ModelRenderProperties.fromResolvedModel(baker, resolved, textures);
        var quads = new QuadCollection.Builder();
        for (var quad : resolved.bakeTopGeometry(textures, baker, BlockModelRotation.IDENTITY).getAll()) {
            var material = quad.materialInfo();
            var unlit = baker.interner().materialInfo(new BakedQuad.MaterialInfo(material.sprite(), material.layer(),
                    NeoForgeRenderTypes.getItemCutoutUnlit(material.sprite().atlasLocation()),
                    material.tintIndex(), false, material.lightEmission(), false));
            quads.addUnculledFace(new BakedQuad(quad.position0(), quad.position1(), quad.position2(), quad.position3(),
                    quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(),
                    quad.direction(), unlit, quad.bakedNormals(), quad.bakedColors()));
        }
        return new CuboidItemModelWrapper(List.of(), quads.build(), properties, transformation);
    }
}
