#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_entityhidertest.py.

Breaks Entity hider and the client's hooks for it one plausible way at a time. The hooks are the
point: each place the client puts a player, an npc or a projectile in the scene asks, and a
mutation that stops one asking is a hidden thing that is drawn and clickable after all.

    python3 tools/clienttests/mutate_entityhider.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from markers_mutate import BUILTIN, CLIENT, HERE, PLUGIN_API, run  # noqa: E402

PLUGIN = os.path.join(BUILTIN, 'EntityHiderPlugin.java')
MANAGER = os.path.join(PLUGIN_API, 'PluginManager.java')
RUNNER = os.path.join(HERE, 'run_entityhidertest.py')

MUTS = [
    # ---- THE CLIENT'S HOOKS.
    (CLIENT, 'npcs put in the scene without asking',
     '\n\t\t\t\t&& !this.hiddenNpc(this.npcIds[var4], var5, false)) {',
     ') {'),
    (CLIENT, 'players put in the scene without asking',
     'if (var5 != null && var5.method351() && !this.hiddenPlayer(var5, false)) {',
     'if (var5 != null && var5.method351()) {'),
    (CLIENT, 'projectiles put in the scene without asking',
     'if (!this.hidingEntities || !this.plugins.hidesProjectiles()) {',
     'if (true) {'),
    (CLIENT, 'the words over everyone drawn without asking',
     'if (var19 != null && var19.method351() && !this.hiddenOverhead(var19,',
     'if (var19 != null && var19.method351() && !this.hiddenOverhead(null,'),
    (CLIENT, 'your pet never recognised as yours',
     'boolean yours = index >= 0 && index == this.followerNpcIndex;',
     'boolean yours = false;'),
    (CLIENT, "nobody else's pet recognised as a pet",
     'boolean someones = !yours && (type.follower || shown.follower);',
     'boolean someones = false;'),

    # ---- THE MANAGER.
    (MANAGER, 'a hider that throws hiding everyone',
     '\t\t\t\tif (list[i].hidePlayer(name == null ? "" : name, self, overhead)) {\n\t\t\t\t\treturn true;\n'
     '\t\t\t\t}\n\t\t\t} catch (Throwable error) {\n\t\t\t\tthis.hiderThrew(i, error);\n\t\t\t\treturn false;',
     '\t\t\t\tif (list[i].hidePlayer(name == null ? "" : name, self, overhead)) {\n\t\t\t\t\treturn true;\n'
     '\t\t\t\t}\n\t\t\t} catch (Throwable error) {\n\t\t\t\tthis.hiderThrew(i, error);\n\t\t\t\treturn true;'),
    (MANAGER, 'a hider that throws left on to throw every frame',
     '\t\tif (owner != null) {\n\t\t\tthis.disableFaulty(owner, "it kept throwing while hiding players and npcs");\n\t\t}',
     ''),

    # ---- THE PLUGIN'S RULES.
    (PLUGIN, 'the words over you following your model, not their own switch',
     'return overhead ? this.selfOverhead : this.self;',
     'return this.self;'),
    (PLUGIN, 'a friend in your clan hidden with the clan',
     '\t\t\thidden = this.friends;',
     '\t\t\thidden = this.friends || this.clan && this.ctx.isClanMember(name);'),
    (PLUGIN, 'the words over a hidden player always hidden, whatever the switch says',
     'return hidden && (!overhead || this.othersOverhead);',
     'return hidden;'),
    (PLUGIN, 'your pet hidden by "every npc"',
     '\t\tif (isYourPet) {\n\t\t\treturn this.yourPet;\n\t\t}',
     ''),
    (PLUGIN, "other people's pets never hidden",
     'if (someonesPet && this.otherPets) {',
     'if (false) {'),
    (PLUGIN, 'a name matched on its start alone, so Man hides Manager',
     '\t\treturn p == pattern.length();',
     '\t\treturn p > 0 || pattern.length() == 0;'),
    (PLUGIN, 'names matched with their case, so goblin misses a Goblin',
     'wildcard(term.toLowerCase(), name.trim().toLowerCase())',
     'wildcard(term, name.trim())'),
    (PLUGIN, 'projectiles hidden whatever the switch says',
     'return EntityHiderPlugin.this.projectiles;',
     'return true;'),
]

if __name__ == '__main__':
    sys.exit(run('entityhider', MUTS, RUNNER))
