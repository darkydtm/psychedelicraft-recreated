import argparse
import io
import json
from collections import Counter
from pathlib import Path
from zipfile import ZipFile


def require(condition, message):
	if not condition:
		raise SystemExit(message)


def metadata(jar):
	return json.loads(jar.read('fabric.mod.json'))


def normalize_json(value):
	if isinstance(value, dict):
		value = {key: normalize_json(item) for key, item in value.items()}
		# these fluids are selected from an unordered set by the loot function
		if value.get('function') == 'psychedelicraft:set_fluids' and isinstance(value.get('fluid'), list):
			value['fluid'].sort()
		if value.get('type') == 'psychedelicraft:hardening':
			for key in ('require', 'reject', 'allow'):
				entries = value.get('impurities', {}).get(key)
				if isinstance(entries, list):
					entries.sort()
	elif isinstance(value, list):
		value = [normalize_json(item) for item in value]
	return value


def resources(jar):
	return {name for name in jar.namelist() if name.startswith(('assets/', 'data/')) and not name.endswith('/')}


def nested_metadata(jar):
	mods = {}
	for entry in metadata(jar).get('jars', []):
		with ZipFile(io.BytesIO(jar.read(entry['file']))) as nested:
			mod = metadata(nested)
			require(mod['id'] not in mods, f'Duplicate embedded mod {mod["id"]}')
			mods[mod['id']] = (entry['file'], mod)
	return mods


def compare(original, candidate):
	with ZipFile(original) as base, ZipFile(candidate) as mod:
		base_meta, mod_meta = metadata(base), metadata(mod)
		require(base_meta['id'] == mod_meta['id'] == 'psychedelicraft', 'Incorrect production mod id')
		require(base_meta['version'] == '1.8.9+1.20.1', 'Incorrect reference release')
		for key in ('entrypoints', 'depends', 'accessWidener', 'environment'):
			require(base_meta[key] == mod_meta[key], f'Changed release metadata: {key}')
		require(set(base_meta['mixins']) <= set(mod_meta['mixins']), 'Missing original mixin config')
		require('psychedelicraft.create.mixin.json' in mod_meta['mixins'], 'Missing optional Create mixin config')
		for config in mod_meta['mixins']:
			require(config in mod.namelist(), f'Missing packaged mixin config: {config}')
		require('create' not in mod_meta['depends'], 'Create is required by the release JAR')
		duplicates = [name for name, count in Counter(mod.namelist()).items() if count > 1]
		require(not duplicates, f'Duplicate release archive paths: {duplicates}')
		bundled = nested_metadata(mod)
		require('tla-api' in bundled and bundled == nested_metadata(base), 'Changed embedded release mods or TlaApi metadata')
		require(not any(name.startswith(('com/simibubi/create/', 'ivorius/psychedelicraft/releasetest/')) for name in mod.namelist()),
			'Create or release test classes escaped into the production JAR')

		original_paths, candidate_paths = resources(base), resources(mod)
		missing = sorted(original_paths - candidate_paths)
		require(not missing, 'Missing release resources:\n' + '\n'.join(missing))
		added_recipes = sorted(path for path in candidate_paths - original_paths
			if path.startswith('data/') and path.split('/')[2:3] == ['recipes'] and path.endswith('.json'))
		require(not added_recipes, 'Unexpected new recipes:\n' + '\n'.join(added_recipes))
		changed = []
		for path in sorted(original_paths):
			a, b = base.read(path), mod.read(path)
			if path.endswith('.json'):
				a, b = (normalize_json(json.loads(contents)) for contents in (a, b))
				if path == 'assets/psychedelicraft/lang/en_us.json':
					updated = {
						'commands.drug.fail.set.other': '%2$s is not a valid drug type',
						'commands.drug.fail.add.other': '%2$s is not a valid drug type',
						'commands.drug.success.add.all.other': "Added %2$s to all of %1$s's drug levels",
						'commands.drug.fail.lock.other': '%2$s is not a valid drug type',
						'commands.drug.fail.unlock.other': '%2$s is not a valid drug type',
						'commands.drug.unlock.changed': 'Your %1$s drug level has been unlocked',
					}
					a.update(updated)
					b = {key: b[key] for key in a if key in b}
			elif path.endswith('.glsl'):
				a, b = a.splitlines(), b.splitlines()
			if a != b:
				changed.append(path)
		require(not changed, 'Changed release resources:\n' + '\n'.join(changed))
		paths = ('data/psychedelicraft/recipes/', 'data/psychedelicraft/advancements/recipes/',
			'assets/psychedelicraft/models/item/', 'data/psychedelicraft/loot_tables/',
			'data/psychedelicraftmc/loot_tables/', 'data/psychedelicraft/tags/', 'data/minecraft/tags/', 'data/c/tags/')
		for prefix in paths:
			print(f'{sum(name.startswith(prefix) for name in original_paths)} preserved: {prefix}')
		print(f'{len(original_paths)} original archive resources preserved')


if __name__ == '__main__':
	parser = argparse.ArgumentParser()
	parser.add_argument('original', type=Path)
	parser.add_argument('candidate', type=Path)
	args = parser.parse_args()
	compare(args.original, args.candidate)
