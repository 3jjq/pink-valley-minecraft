package pinkvalley.core;

/** One entry of an actor's drop list. */
public class DropItem {
	public String name = "none";
	public int probability, amount;
	public DropItem next;
}
