package com.pitlane.obd;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Byte stream transport to an ELM327: Bluetooth Classic SPP or BLE GATT. */
interface ObdTransport {
    InputStream getInputStream() throws IOException;

    OutputStream getOutputStream() throws IOException;

    void close();
}
