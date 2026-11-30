package main;

import controller.AppServer;

import java.util.logging.Level;
import java.util.logging.Logger;

public class MainApp {
    private static final Logger LOGGER = Logger.getLogger(MainApp.class.getName());

    public static void main(String[] args) {
        try {
            LOGGER.info("Starting SI-Paket HTTP Server...");
            AppServer.main(args);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to start server: " + e.getMessage(), e);
            System.exit(1);
        }
    }
}