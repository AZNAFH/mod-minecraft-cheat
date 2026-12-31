package dev.autonoma.human;

import java.util.Random;

/**
 * Generates human-like action delays using a clamped Gaussian distribution.
 */
public final class GaussianTimer {
    private final Random random = new Random();
    private long nextReadyTimeMs = 0L;

    public void schedule(double meanMs, double stdDevMs, double minMs, double maxMs) {
        double sample = meanMs + random.nextGaussian() * stdDevMs;
        double clamped = Math.max(minMs, Math.min(maxMs, sample));
        nextReadyTimeMs = System.currentTimeMillis() + Math.round(clamped);
    }

    /**
     * Scales delay naturally based on the GUI "Kecepatan Natural" slider (0.0 = Santai, 1.0 = Cepat).
     */
    public void scheduleBySpeed(double naturalSpeed, double slowMeanMs, double fastMeanMs, double stdRatio) {
        double t = Math.max(0.0, Math.min(1.0, naturalSpeed));
        double mean = slowMeanMs + (fastMeanMs - slowMeanMs) * t;
        double std = mean * Math.max(0.05, stdRatio);
        schedule(mean, std, Math.max(25.0, mean * 0.45), mean * 1.9);
    }

    public boolean isReady() {
        return System.currentTimeMillis() >= nextReadyTimeMs;
    }

    public long remainingMs() {
        return Math.max(0L, nextReadyTimeMs - System.currentTimeMillis());
    }

    public void reset() {
        nextReadyTimeMs = 0L;
    }

    public double nextGaussian(double mean, double stdDev, double min, double max) {
        double v = mean + random.nextGaussian() * stdDev;
        return Math.max(min, Math.min(max, v));
    }

    public double nextDouble() {
        return random.nextDouble();
    }
}
