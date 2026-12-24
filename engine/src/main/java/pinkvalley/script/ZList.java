package pinkvalley.script;

import java.util.ArrayList;

/** Array&lt;T&gt;. Values are boxed. */
public final class ZList extends ArrayList<Object> {
	private final Object zero;

	public ZList(Object zero) { this.zero = zero; }
	public ZList() { this(null); }

	public int push(Object o) { add(o); return size() - 1; }
	public boolean pop() { if (isEmpty()) return false; removeLast(); return true; }
	public int find(Object o) { int i = indexOf(o); return i < 0 ? size() : i; }
	public void delete(int i, int n) { if (i < size()) removeRange(i, Math.min(size(), i + n)); }
	public void insert(int i, Object o) { while (size() < i) add(zero); add(i, o); }
	public void resize(int n) { while (size() < n) add(zero); if (size() > n) removeRange(n, size()); }
	public int reserve(int n) { int s = size(); resize(s + n); return s; }
	public void copy(ZList o) { if (o != this) { clear(); addAll(o); } }
	public void move(ZList o) { copy(o); o.clear(); }
	public void append(ZList o) { addAll(new ArrayList<>(o)); }
	public void shrinktofit() {}
	public int max() { return size(); }
}
