package com.jobpulse.notify;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class DigestSchedulerTest {

    private DigestScheduler scheduler(boolean lockAcquired, DigestService digestService) throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true);
        when(result.getBoolean(1)).thenReturn(lockAcquired);
        when(statement.executeQuery()).thenReturn(result);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(dataSource.getConnection()).thenReturn(connection);
        return new DigestScheduler(digestService, dataSource);
    }

    @Test
    void runsDigestsWhenLockAcquired() throws Exception {
        DigestService digestService = mock(DigestService.class);
        scheduler(true, digestService).runDueDigests();
        verify(digestService).publishDueDigests();
    }

    @Test
    void skipsRunWhenAnotherInstanceHoldsLock() throws Exception {
        DigestService digestService = mock(DigestService.class);
        scheduler(false, digestService).runDueDigests();
        verify(digestService, never()).publishDueDigests();
    }
}
