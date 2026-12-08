package library;

// снимок не содержит ссылок на изменяемые узлы настоящего дерева
public class TreeSnapshot {
    public Object[] keys;
    public int[] counts;
    public int[] left;
    public int[] right;
    public int[] parent;
    public int[] depth;
    public boolean[] visited;
    public int root = -1;
    public int height;
    public int size;

    public TreeSnapshot() { }

    public TreeSnapshot(int count) {
        keys = new Object[count]; counts = new int[count];
        left = new int[count]; right = new int[count]; parent = new int[count];
        depth = new int[count]; visited = new boolean[count];
    }
}
