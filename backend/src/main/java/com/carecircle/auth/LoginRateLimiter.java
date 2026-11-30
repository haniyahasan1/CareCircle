package com.carecircle.auth;

import com.carecircle.common.error.RateLimitedException;
import com.carecircle.common.security.SecureTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Slows down password guessing, with counters in Redis (shared by every copy of the app).
 *
 * <ul>
 *   <li><b>Per email:</b> 5 wrong passwords in 15 minutes locks further attempts for that email
 *       until the window ends. A correct password resets the count. This protects one account
 *       from being guessed.</li>
 *   <li><b>Per IP address:</b> 30 attempts a minute, right or wrong. This stops one machine
 *       trying many different accounts.</li>
 * </ul>
 * Over a limit, the API answers 429 with a Retry-After header.
 *
 * <h2>Fixed-window counters</h2>
 * A counter key is created by the first attempt and expires after the window. INCR and setting
 * the expiry must happen together: if the app crashed in between, the key would never expire
 * and that email would stay locked forever. A tiny Lua script runs both inside Redis as one
 * atomic step.
 *
 * <p>If Redis is down, logins are allowed ("fail open"): being able to log in to record a dose
 * matters more than rate limiting for a few minutes. The choice is logged.
 */
@Component
public class LoginRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(LoginRateLimiter.class);

    /** INCR the key; on the first increment, set its expiry. Returns the new count. */
    private static final RedisScript<Long> INCREMENT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
              redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final LoginRateLimitProperties limits;

    public LoginRateLimiter(StringRedisTemplate redis, LoginRateLimitProperties limits) {
        this.redis = redis;
        this.limits = limits;
    }

    /** Call before checking the password. Throws RateLimitedException when over a limit. */
    public void checkAllowed(String ip, String normalizedEmail) {
        try {
            String ipKey = "ratelimit:login:ip:" + ip;
            if (increment(ipKey, limits.ipWindow()) > limits.maxAttemptsPerIp()) {
                throw tooMany(ipKey, "Too many login attempts from your network.");
            }
            String emailKey = emailKey(normalizedEmail);
            String failures = redis.opsForValue().get(emailKey);
            if (failures != null && Long.parseLong(failures) >= limits.maxFailuresPerEmail()) {
                throw tooMany(emailKey, "Too many incorrect passwords for this account.");
            }
        } catch (RateLimitedException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Login rate limiting unavailable, allowing the attempt: {}", e.getMessage());
        }
    }

    public void recordFailure(String normalizedEmail) {
        try {
            increment(emailKey(normalizedEmail), limits.emailWindow());
        } catch (RuntimeException e) {
            log.warn("Could not record a failed login: {}", e.getMessage());
        }
    }

    public void recordSuccess(String normalizedEmail) {
        try {
            redis.delete(emailKey(normalizedEmail));
        } catch (RuntimeException e) {
            log.warn("Could not reset failed logins: {}", e.getMessage());
        }
    }

    /** The email is hashed, so the Redis keys don't list people's addresses. */
    private static String emailKey(String normalizedEmail) {
        return "ratelimit:login:email:" + SecureTokens.hash(normalizedEmail);
    }

    private long increment(String key, Duration window) {
        return redis.execute(INCREMENT, List.of(key), String.valueOf(window.toMillis()));
    }

    private RateLimitedException tooMany(String key, String reason) {
        Long ttlSeconds = redis.getExpire(key);
        Duration wait = Duration.ofSeconds(ttlSeconds == null || ttlSeconds < 1 ? 1 : ttlSeconds);
        long minutes = Math.max(1, (wait.toSeconds() + 59) / 60);
        return new RateLimitedException(reason + " Please wait " + minutes + (minutes == 1 ? " minute" : " minutes")
                + " and try again.", wait);
    }
}
