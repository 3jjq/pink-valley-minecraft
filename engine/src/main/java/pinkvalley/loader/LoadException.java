package pinkvalley.loader;

/** The player's files are missing, damaged or not what the mod expects. The message is shown to the player. */
public class LoadException extends RuntimeException {
	public LoadException(String message) {
		super(message);
	}

	public LoadException(String message, Throwable cause) {
		super(message, cause);
	}
}
