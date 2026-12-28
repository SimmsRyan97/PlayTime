package com.whiteiverson.minecraft.playtime_plugin;

/**
 * TickTask is a Runnable that processes player data at regular intervals.
 */
public class TickTask implements Runnable {
	
	private final Main main;
	
	public TickTask() {
		this.main = Main.getInstance();
	}
    
    /**
     * Executes the task to process players.
     * This method is called by the Bukkit scheduler.
     */
    @Override
    public void run() {
        main.getPlayTimeHandler().processPlayers();
    }
}