package pinkvalley.core;

/** Something that acts every tic. */
public class Thinker extends ZObject {
	public Level level;
	public int statnum = 100;

	public void Tick() {}
	public void PostBeginPlay() {}
	public void ChangeStatNum(int n) { statnum = n; }
}
