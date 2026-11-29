#!/usr/bin/env python3
"""A left-click on a name in the chatbox opens the menu; it never removes a friend.

DeathPlateau-Bugs#126. Players were losing friends one at a time. addSocialMenuOptions() puts
"Remove friend" as the TOP row for a name already on the list, and the top row is what a
left-click runs. The left-click guard - "open the menu instead" - asked isAddFriendOption(), which
only knew "Add friend" (action 762). So one left-click on a friend's chat line, public, private or
clan, sent FRIENDLIST_DEL with no confirmation and no message, and the server deleted the row.

The methods are sliced out of the real Client.java and run against stub collaborators, so this
tests the code that ships, not a copy of it. The two left-click sites live inside methods far too
large to lift out, so those are checked in source: both must ask isAddFriendOption().

Exit 0 pass, 1 fail, 2 skipped (no javac).

    python3 tools/clienttests/run_friendmenutest.py
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')


def read(p):
    with open(p, encoding='utf-8', newline='') as f:
        return f.read().replace('\r\n', '\n')


def method(src, sig):
    i = src.find(sig)
    if i < 0:
        raise SystemExit('run_friendmenutest: no method "%s" in Client.java' % sig)
    j = src.index('{', i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == '{':
            depth += 1
        elif src[k] == '}':
            depth -= 1
            if depth == 0:
                return src[i:k + 1]
    raise SystemExit('run_friendmenutest: unbalanced braces in %s' % sig)


# The left-click decision, as the chat input path writes it. Matched loosely on whitespace so a
# reformat does not break it, and exactly on the condition, which is what this suite is about.
CLICK = re.compile(r'if \(var2 == 1 && \(this\.oneMouseButton == 1 \|\| this\.isAddFriendOption\(this\.menuSize - 1\)\) && this\.menuSize > 2\) \{\s*var2 = 2;\s*\}')

SHELL = r'''
public class FriendMenuTest {
	int[] menuAction = new int[500];
	String[] menuOption = new String[500];
	int menuSize;
	int oneMouseButton = 0;
	java.util.Set<String> friends = new java.util.HashSet<>();
	java.util.Set<String> ignores = new java.util.HashSet<>();
	java.util.List<String> sent = new java.util.ArrayList<>();

	boolean isOnFriendList(String n) { return friends.contains(n); }
	boolean isOnIgnoreList(String n) { return ignores.contains(n); }
	void addPluginNameOptions(String a, String b, int o) {}

	void useMenuOption(int i) {
		int a = menuAction[i];
		if (a >= 2000) a -= 2000;
		if (a == 775) sent.add("FRIENDLIST_DEL");
		else if (a == 762) sent.add("FRIENDLIST_ADD");
		else if (a == 574) sent.add("IGNORELIST_ADD");
		else if (a == 859) sent.add("IGNORELIST_DEL");
		else sent.add("action " + a);
	}

	%(add)s

	%(isadd)s

	/** A left-click on a chat line from `name`, at the private-chat offset `offset`. */
	String leftClick(String name, int offset) {
		menuOption[0] = "Cancel";
		menuAction[0] = 1016;
		menuSize = 1;
		addSocialMenuOptions(name, offset);
		int var2 = 1;
		%(click)s
		if (var2 == 2) return "menu";
		useMenuOption(menuSize - 1);
		return String.join(",", sent);
	}

	static int ok = 0, bad = 0;
	static void check(boolean pass, String what) {
		if (pass) { ok++; System.out.println("  ok    " + what); }
		else { bad++; System.out.println("FAIL   " + what); }
	}

	public static void main(String[] args) {
		FriendMenuTest t = new FriendMenuTest();
		check(t.leftClick("bob", 0).equals("menu"), "a left-click on a stranger's name opens the menu (Add friend is not run)");

		t = new FriendMenuTest();
		t.friends.add("bob");
		String r = t.leftClick("bob", 0);
		check(r.equals("menu"), "a left-click on a FRIEND's name opens the menu (got: " + r + ")");
		check(!t.sent.contains("FRIENDLIST_DEL"), "...and no FRIENDLIST_DEL is sent, so the friend is not removed");

		t = new FriendMenuTest();
		t.friends.add("bob");
		r = t.leftClick("bob", 2000);
		check(r.equals("menu"), "the same for a split private chat line, whose actions carry the 2000 offset (got: " + r + ")");

		t = new FriendMenuTest();
		t.friends.add("bob");
		t.ignores.add("bob");
		r = t.leftClick("bob", 0);
		check(r.equals("menu"), "a name on both lists still opens the menu (got: " + r + ")");

		// The menu itself is unchanged: Remove friend is still offered, and still works when chosen.
		t = new FriendMenuTest();
		t.friends.add("bob");
		t.menuOption[0] = "Cancel";
		t.menuAction[0] = 1016;
		t.menuSize = 1;
		t.addSocialMenuOptions("bob", 0);
		check(t.menuOption[t.menuSize - 1].startsWith("Remove friend"), "a friend's name still offers Remove friend");
		t.useMenuOption(t.menuSize - 1);
		check(t.sent.contains("FRIENDLIST_DEL"), "...and choosing it from the menu still removes them");

		System.out.println();
		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}
}
'''


def main():
    if not shutil.which('javac') or not shutil.which('java'):
        print('SKIP: javac/java not found')
        return 2
    src = read(CLIENT)
    add = method(src, 'public void addSocialMenuOptions(String name, int offset)')
    isadd = method(src, 'public boolean isAddFriendOption(int arg0)')

    clicks = CLICK.findall(src)
    left_sites = len(re.findall(r'this\.isAddFriendOption\(this\.menuSize - 1\)', src))
    fail = 0

    def source_check(ok, what):
        nonlocal fail
        print(('  ok    ' if ok else 'FAIL   ') + what)
        if not ok:
            fail += 1

    print('== in source')
    source_check(left_sites == 2, 'both left-click sites (the viewport and the chat path) ask isAddFriendOption() (%d found)' % left_sites)
    source_check(len(clicks) >= 1, 'the chat path\'s left-click decision is the one this suite runs')
    if not clicks:
        return 1

    print('== run')
    work = tempfile.mkdtemp(prefix='friendmenu')
    try:
        with open(os.path.join(work, 'FriendMenuTest.java'), 'w', encoding='utf-8') as f:
            f.write(SHELL % {'add': add, 'isadd': isadd, 'click': clicks[0]})
        c = subprocess.run(['javac', '-d', work, os.path.join(work, 'FriendMenuTest.java')], capture_output=True, text=True)
        if c.returncode != 0:
            print('FAIL   the sliced methods compile\n' + c.stderr[-2000:])
            return 1
        r = subprocess.run(['java', '-cp', work, 'FriendMenuTest'], capture_output=True, text=True)
        sys.stdout.write(r.stdout)
        if r.returncode != 0 and 'FAIL' not in r.stdout:
            print('FAIL   the test ran to the end\n' + r.stderr[-2000:])
            return 1
        return 1 if (r.returncode != 0 or fail) else 0
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
