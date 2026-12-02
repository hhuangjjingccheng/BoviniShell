package com.jgl.bovinishell.serial;

/**
 * 串口物理调制解调器控制线实时电平快照 (SerialPinState)。
 */
public record SerialPinState(
        boolean cts,
        boolean dsr,
        boolean dcd,
        boolean ri,
        boolean dtr,
        boolean rts
) {
    public static SerialPinState inactive() {
        return new SerialPinState(false, false, false, false, false, false);
    }
}
