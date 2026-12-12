package app.mcreatormobile.workspace.codegen.ftl

/**
 * The portal block of a `dimension` element, written by this app instead of the generator's templates (those copy the portal
 * classes out of Minecraft's own source code, which a phone does not have). It lights like the nether portal (an igniter item or
 * the game's flint and steel is not needed: the igniter calls [portalSpawn]), teleports entities between the overworld and the
 * dimension and builds a portal on the other side when there is none.
 *
 * [newApi] is true for the 26.x line of Minecraft (renamed classes, an extra `entityInside` and `teleportTo` argument).
 */
object PortalJava {
    class Params(
        val pkg: String, val name: String, val modid: String, val registryname: String,
        val blocksClass: String, val upper: String, val frameId: String, val luminance: Int, val particle: String, val sound: String, val newApi: Boolean,
    )

    fun block(p: Params): String {
        val id = if (p.newApi) "Identifier" else "ResourceLocation"
        val getBlock = if (p.newApi) "BuiltInRegistries.BLOCK.getValue($id.parse(FRAME_ID))" else "BuiltInRegistries.BLOCK.get($id.parse(FRAME_ID))"
        val getSound = if (p.newApi) "BuiltInRegistries.SOUND_EVENT.getValue($id.parse(\"${p.sound}\"))" else "BuiltInRegistries.SOUND_EVENT.get($id.parse(\"${p.sound}\"))"
        val updateShape = if (p.newApi)
            "@Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighborState, RandomSource random) {\n\t\treturn keep(state, direction, neighborState) ? state : Blocks.AIR.defaultBlockState();\n\t}"
        else
            "@Override protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {\n\t\treturn keep(state, direction, neighborState) ? state : Blocks.AIR.defaultBlockState();\n\t}"
        val inside = if (p.newApi)
            "@Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effectApplier, boolean isPrecise) {\n\t\ttravel(level, pos, entity);\n\t}"
        else
            "@Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {\n\t\ttravel(level, pos, entity);\n\t}"
        val teleportEnd = if (p.newApi) ", true" else ""
        val sound = if (p.sound.isBlank()) "" else """
		if (random.nextInt(110) == 0)
			world.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, $getSound, SoundSource.BLOCKS, 0.5f, random.nextFloat() * 0.4f + 0.8f, false);"""
        return """
package ${p.pkg}.block;

public class ${p.name}PortalBlock extends Block {

	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	protected static final VoxelShape X_AXIS_AABB = Block.box(0.0, 0.0, 6.0, 16.0, 16.0, 10.0);
	protected static final VoxelShape Z_AXIS_AABB = Block.box(6.0, 0.0, 0.0, 10.0, 16.0, 16.0);
	private static final String FRAME_ID = "${p.frameId}";
	private static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, $id.parse("${p.modid}:${p.registryname}"));
	private static final Map<UUID, Long> COOLDOWN = new HashMap<>();

	public ${p.name}PortalBlock(BlockBehaviour.Properties properties) {
		super(properties.noCollision().randomTicks().pushReaction(PushReaction.IMMOVEABLE).strength(-1.0F).sound(SoundType.GLASS)
				.lightLevel(state -> ${p.luminance}).noLootTable());
		this.registerDefaultState(this.stateDefinition.any().setValue(AXIS, Direction.Axis.X));
	}

	@Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS);
	}

	@Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.Z ? Z_AXIS_AABB : X_AXIS_AABB;
	}

	private static Block frameBlock() {
		return $getBlock;
	}

	private static boolean isFrame(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(FRAME_ID);
	}

	private static boolean keep(BlockState state, Direction direction, BlockState neighbor) {
		Direction.Axis axis = state.getValue(AXIS);
		if (direction.getAxis() != Direction.Axis.Y && direction.getAxis() != axis)
			return true;
		return neighbor.getBlock() instanceof ${p.name}PortalBlock || isFrame(neighbor);
	}

	$updateShape

	$inside

	/** Lights a portal in the frame around pos (an empty block inside it); false when there is no complete frame. */
	public static boolean portalSpawn(Level world, BlockPos pos) {
		return tryLight(world, pos, Direction.Axis.X) || tryLight(world, pos, Direction.Axis.Z);
	}

	private static boolean tryLight(Level world, BlockPos pos, Direction.Axis axis) {
		Direction pos1 = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		Direction neg = pos1.getOpposite();
		BlockPos start = pos;
		for (int n = 0; n < 21 && world.isEmptyBlock(start.below()); n++)
			start = start.below();
		if (!world.isEmptyBlock(start) || !isFrame(world.getBlockState(start.below())))
			return false;
		BlockPos origin = start;
		for (int n = 0; n < 21 && world.isEmptyBlock(origin.relative(neg)) && isFrame(world.getBlockState(origin.relative(neg).below())); n++)
			origin = origin.relative(neg);
		if (!isFrame(world.getBlockState(origin.relative(neg))))
			return false;
		int width = 0;
		while (width < 21 && world.isEmptyBlock(origin.relative(pos1, width)) && isFrame(world.getBlockState(origin.relative(pos1, width).below())))
			width++;
		if (width < 2 || !isFrame(world.getBlockState(origin.relative(pos1, width))))
			return false;
		int height = 0;
		boolean closed = false;
		while (height < 21 && !closed) {
			if (!isFrame(world.getBlockState(origin.relative(neg).above(height))) || !isFrame(world.getBlockState(origin.relative(pos1, width).above(height))))
				return false;
			for (int i = 0; i < width; i++) {
				BlockState there = world.getBlockState(origin.relative(pos1, i).above(height));
				if (!there.isAir()) {
					if (!isFrame(there))
						return false;
					closed = true;
				}
			}
			if (!closed)
				height++;
		}
		if (!closed || height < 3)
			return false;
		for (int i = 0; i < width; i++)
			for (int j = 0; j < height; j++) {
				BlockPos at = origin.relative(pos1, i).above(j);
				if (!world.getBlockState(at).isAir())
					return false;
			}
		BlockState portal = ${p.blocksClass}.${p.upper}_PORTAL.get().defaultBlockState().setValue(AXIS, axis);
		for (int i = 0; i < width; i++)
			for (int j = 0; j < height; j++)
				world.setBlock(origin.relative(pos1, i).above(j), portal, 18);
		return true;
	}

	private void travel(Level level, BlockPos pos, Entity entity) {
		if (!(level instanceof ServerLevel serverLevel) || entity.isPassenger() || entity.isVehicle() || !entity.canUsePortal(false))
			return;
		long now = level.getGameTime();
		Long until = COOLDOWN.get(entity.getUUID());
		if (until != null && until > now) {
			COOLDOWN.put(entity.getUUID(), now + 40);
			return;
		}
		ServerLevel target = serverLevel.getServer().getLevel(serverLevel.dimension() == DIMENSION ? Level.OVERWORLD : DIMENSION);
		if (target == null)
			return;
		BlockPos exit = findOrCreate(target, pos);
		if (COOLDOWN.size() > 256)
			COOLDOWN.values().removeIf(t -> t < now);
		COOLDOWN.put(entity.getUUID(), now + 100);
		entity.teleportTo(target, exit.getX() + 0.5, exit.getY(), exit.getZ() + 0.5, Set.of(), entity.getYRot(), entity.getXRot()$teleportEnd);
	}

	private BlockPos findOrCreate(ServerLevel target, BlockPos from) {
		int bx = from.getX(), bz = from.getZ();
		int minY = target.dimensionType().minY();
		int maxY = minY + target.dimensionType().height() - 1;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (int dx = -8; dx <= 8; dx++)
			for (int dz = -8; dz <= 8; dz++) {
				target.getChunk((bx + dx) >> 4, (bz + dz) >> 4);
				for (int y = maxY; y >= minY; y--) {
					m.set(bx + dx, y, bz + dz);
					if (target.getBlockState(m).getBlock() instanceof ${p.name}PortalBlock) {
						while (y > minY && target.getBlockState(m.set(bx + dx, y - 1, bz + dz)).getBlock() instanceof ${p.name}PortalBlock)
							y--;
						double d = dx * dx + dz * dz;
						if (d < bestDistance) {
							bestDistance = d;
							best = new BlockPos(bx + dx, y, bz + dz);
						}
						break;
					}
				}
			}
		if (best != null)
			return best;
		target.getChunk(bx >> 4, bz >> 4);
		int y = target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
		y = Math.max(minY + 5, Math.min(y, maxY - 8));
		build(target, new BlockPos(bx, y, bz));
		return new BlockPos(bx, y, bz);
	}

	/** A 2x3 portal in a frame of the frame block, standing on a small platform, at the given base position. */
	private void build(ServerLevel level, BlockPos base) {
		Block frame = frameBlock();
		BlockState portal = defaultBlockState().setValue(AXIS, Direction.Axis.X);
		for (int dx = -1; dx <= 2; dx++)
			for (int dy = -1; dy <= 3; dy++)
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos at = base.offset(dx, dy, dz);
					boolean border = dx == -1 || dx == 2 || dy == -1 || dy == 3;
					if (dz == 0)
						level.setBlock(at, border ? frame.defaultBlockState() : portal, 18);
					else
						level.setBlock(at, dy == -1 ? frame.defaultBlockState() : Blocks.AIR.defaultBlockState(), 18);
				}
	}

	@Override public void animateTick(BlockState state, Level world, BlockPos pos, RandomSource random) {
		for (int i = 0; i < 4; i++) {
			double px = pos.getX() + random.nextFloat();
			double py = pos.getY() + random.nextFloat();
			double pz = pos.getZ() + random.nextFloat();
			double vx = (random.nextFloat() - 0.5) / 2.;
			double vy = (random.nextFloat() - 0.5) / 2.;
			double vz = (random.nextFloat() - 0.5) / 2.;
			int j = random.nextInt(4) - 1;
			if (world.getBlockState(pos.west()).getBlock() != this && world.getBlockState(pos.east()).getBlock() != this) {
				px = pos.getX() + 0.5 + 0.25 * j;
				vx = random.nextFloat() * 2 * j;
			} else {
				pz = pos.getZ() + 0.5 + 0.25 * j;
				vz = random.nextFloat() * 2 * j;
			}
			world.addParticle(${p.particle}, px, py, pz, vx, vy, vz);
		}$sound
	}
}
""".trimStart()
    }
}
