package lab.flom.control;

import java.io.IOException;

/** Keeps a serial result readable after the current screen switches languages. */
record PumpText(String chinese, String english, boolean warning) {
    static PumpText msg(String chinese, String english) { return new PumpText(chinese, english, false); }
    static PumpText raw(String value) { return msg(value, value); }

    static PumpText failure(Throwable error) {
        if (error instanceof Problem problem) return problem.text;
        return error.getMessage() == null
                ? msg("通信失败", "Communication failed") : raw(error.getMessage());
    }

    String in(boolean useEnglish) { return useEnglish ? english : chinese; }

    PumpText then(PumpText other) {
        return new PumpText(chinese + other.chinese, english + other.english, warning || other.warning);
    }

    PumpText withWarning(PumpText problem) {
        if (problem == null) return this;
        return new PumpText(chinese + "\n指令反馈 · " + problem.chinese,
                english + "\nCommand response · " + problem.english, true);
    }

    static class Problem extends IOException {
        final PumpText text;

        Problem(PumpText text) {
            super(text.chinese());
            this.text = text;
        }
    }
}
