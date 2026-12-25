package com.pitlane;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class DeviceListScanRecordTest {
    @Test
    public void readsCompleteAndShortenedLocalNames() {
        assertEquals("OBDII", DeviceListActivity.scanRecordName(new byte[]{
                0x02, 0x01, 0x06,
                0x06, 0x09, 'O', 'B', 'D', 'I', 'I'
        }));
        assertEquals("ELM327", DeviceListActivity.scanRecordName(new byte[]{
                0x07, 0x08, 'E', 'L', 'M', '3', '2', '7'
        }));
    }

    @Test
    public void ignoresTruncatedOrMissingNames() {
        assertNull(DeviceListActivity.scanRecordName(null));
        assertNull(DeviceListActivity.scanRecordName(new byte[]{0x06, 0x09, 'O'}));
        assertNull(DeviceListActivity.scanRecordName(new byte[]{0x02, 0x01, 0x06}));
    }
}
