import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.*;

/** gitstray: list git repos under a directory that hold work existing only on this machine. MIT. */
public class Gitstray {
    static class Res { int code; String out; }

    static Res git(Path dir, String... args) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add("git"); cmd.addAll(Arrays.asList(args));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        pb.environment().put("LC_ALL", "C");
        Process p = pb.start();
        String out;
        try (InputStream in = p.getInputStream()) { out = new String(in.readAllBytes(), "UTF-8"); }
        if (!p.waitFor(30, TimeUnit.SECONDS)) { p.destroyForcibly(); throw new IOException("git timed out in " + dir); }
        Res r = new Res(); r.code = p.exitValue(); r.out = out; return r;
    }

    static List<Path> findRepos(Path root, int maxDepth) throws IOException {
        List<Path> repos = new ArrayList<>();
        walk(root, 0, maxDepth, repos);
        Collections.sort(repos);
        return repos;
    }

    static void walk(Path d, int depth, int max, List<Path> out) throws IOException {
        if (Files.exists(d.resolve(".git"))) { out.add(d); return; }
        if (depth >= max) return;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            List<Path> kids = new ArrayList<>();
            for (Path k : ds) {
                String n = k.getFileName().toString();
                if (n.equals("node_modules") || n.startsWith(".")) continue;
                if (Files.isDirectory(k) && !Files.isSymbolicLink(k)) kids.add(k);
            }
            Collections.sort(kids);
            for (Path k : kids) walk(k, depth + 1, max, out);
        } catch (AccessDeniedException e) { /* skip unreadable directory */ }
    }

    static List<String> lines(String s) {
        return Arrays.stream(s.split("\n")).filter(x -> !x.isEmpty()).collect(Collectors.toList());
    }

    /** Returns problems; empty when everything also exists elsewhere. */
    static List<String> inspect(Path repo) throws Exception {
        List<String> p = new ArrayList<>();
        Res st = git(repo, "status", "--porcelain");
        if (st.code != 0) { p.add("git status failed"); return p; }
        int dirty = 0, untracked = 0;
        for (String l : lines(st.out)) { if (l.startsWith("??")) untracked++; else dirty++; }
        if (dirty > 0) p.add(dirty + " uncommitted file" + (dirty == 1 ? "" : "s"));
        if (untracked > 0) p.add(untracked + " untracked file" + (untracked == 1 ? "" : "s"));
        boolean hasRemote = !lines(git(repo, "remote").out).isEmpty();
        boolean hasCommit = git(repo, "rev-parse", "--verify", "-q", "HEAD").code == 0;
        if (!hasRemote) {
            p.add(hasCommit ? "no remote: every commit exists only here" : "no remote, no commits");
        } else if (hasCommit) {
            // commits reachable from local branches but from no remote-tracking ref
            Res un = git(repo, "rev-list", "--count", "--branches", "--not", "--remotes");
            if (un.code == 0) {
                int n = Integer.parseInt(un.out.trim());
                if (n > 0) {
                    List<String> names = new ArrayList<>();
                    for (String b : lines(git(repo, "for-each-ref", "--format=%(refname:short)", "refs/heads").out)) {
                        Res c = git(repo, "rev-list", "--count", b, "--not", "--remotes");
                        if (c.code == 0 && Integer.parseInt(c.out.trim()) > 0) names.add(b + " (" + c.out.trim() + ")");
                    }
                    p.add(n + " commit" + (n == 1 ? "" : "s") + " on no remote: " + String.join(", ", names));
                }
            }
        }
        int stashes = lines(git(repo, "stash", "list").out).size();
        if (stashes > 0) p.add(stashes + " stash" + (stashes == 1 ? "" : "es"));
        return p;
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.toString();
    }

    public static void main(String[] args) throws Exception {
        boolean json = false, all = false; int depth = 3; List<String> roots = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.equals("-h") || a.equals("--help")) {
                System.out.println("usage: java Gitstray.java [--depth N] [--json] [--all] [DIR...]\n"
                    + "Lists git repos under DIR (default .) holding work that exists only on this machine:\n"
                    + "uncommitted or untracked files, commits on no remote, no remote at all, stashes.\n"
                    + "--all also lists clean repos. Exit: 0 nothing stray, 1 stray work found, 2 error.");
                return;
            } else if (a.equals("--json")) json = true;
            else if (a.equals("--all")) all = true;
            else if (a.equals("--depth")) {
                if (i + 1 >= args.length || !args[i + 1].matches("\\d+")) { System.err.println("bad --depth"); System.exit(2); }
                depth = Integer.parseInt(args[++i]);
            } else if (a.startsWith("-")) { System.err.println("unknown option " + a); System.exit(2); }
            else roots.add(a);
        }
        if (roots.isEmpty()) roots.add(".");
        List<Path> repos = new ArrayList<>();
        for (String r : roots) {
            Path p = Paths.get(r);
            if (!Files.isDirectory(p)) { System.err.println("not a directory: " + r); System.exit(2); }
            repos.addAll(findRepos(p.toAbsolutePath().normalize(), depth));
        }
        int stray = 0; List<String> jsonItems = new ArrayList<>();
        for (Path repo : repos) {
            List<String> probs;
            try { probs = inspect(repo); } catch (IOException e) { probs = Arrays.asList("error: " + e.getMessage()); }
            boolean bad = !probs.isEmpty(); if (bad) stray++;
            if (json) {
                if (bad || all) jsonItems.add("{\"path\":\"" + esc(repo.toString()) + "\",\"stray\":" + bad
                    + ",\"problems\":[" + probs.stream().map(x -> "\"" + esc(x) + "\"").collect(Collectors.joining(",")) + "]}");
            } else if (bad) {
                System.out.println(repo);
                for (String x : probs) System.out.println("  - " + x);
            } else if (all) System.out.println(repo + "\n  ok");
        }
        if (json) System.out.println("{\"repos_scanned\":" + repos.size() + ",\"stray\":" + stray + ",\"repos\":[" + String.join(",", jsonItems) + "]}");
        else System.err.println(stray + " of " + repos.size() + " repos hold work that exists only here");
        System.exit(stray > 0 ? 1 : 0);
    }
}
