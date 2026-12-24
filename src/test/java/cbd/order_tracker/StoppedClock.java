package cbd.order_tracker;

import org.mockito.MockedStatic;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

public final class StoppedClock {

	private StoppedClock() {
	}

	public static MockedStatic<Clock> at(String instant) {
		Clock stopped = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
		MockedStatic<Clock> clock = mockStatic(Clock.class, CALLS_REAL_METHODS);
		clock.when(Clock::systemUTC).thenReturn(stopped);
		return clock;
	}
}
