package com.zhongli.yunwei.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RoleInterceptorTest {
    private RoleInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new RoleInterceptor();
    }

    @Test
    void operatorCanRecordMaterialTransaction() throws Exception {
        HttpServletRequest request = request("POST", "/api/material/12/transaction", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);

        assertTrue(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCannotEditMaterialMaster() throws Exception {
        HttpServletRequest request = request("PUT", "/api/material/12", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        assertFalse(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCannotReviewMonitoringData() throws Exception {
        HttpServletRequest request = request("POST", "/api/device/data/10/review", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        assertFalse(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCanSubmitAppendOnlyQcRecord() throws Exception {
        HttpServletRequest request = request("POST", "/api/qc/record", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);

        assertTrue(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCannotCreateTaskFromFailedQcRecord() throws Exception {
        HttpServletRequest request = request("POST", "/api/qc/record/12/task", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        assertFalse(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCanHandleAndResolveAlarmButCannotCreateAlarmTask() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/alarm/21/handle", "user"), response, new Object()));
        assertTrue(interceptor.preHandle(
                request("POST", "/api/alarm/21/resolve", "user"), response, new Object()));

        HttpServletResponse blockedResponse = mock(HttpServletResponse.class);
        when(blockedResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/alarm/21/task", "user"), blockedResponse, new Object()));
    }

    @Test
    void operatorCanAppendOperationalLedger() throws Exception {
        HttpServletRequest request = request("POST", "/api/ledger/waste", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);

        assertTrue(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCannotReviewParameterChangeRequest() throws Exception {
        HttpServletRequest request = request("POST", "/api/ledger/parameter/5/review", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        assertFalse(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCanRecordAndRecoverOperationButCannotApproveOrFile() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/ledger/operation", "user"), response, new Object()));
        assertTrue(interceptor.preHandle(
                request("POST", "/api/ledger/operation/5/recover", "user"), response, new Object()));

        HttpServletResponse reviewResponse = mock(HttpServletResponse.class);
        when(reviewResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/ledger/operation/5/review", "user"), reviewResponse, new Object()));

        HttpServletResponse filingResponse = mock(HttpServletResponse.class);
        when(filingResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/ledger/operation/5/filing", "user"), filingResponse, new Object()));
    }

    @Test
    void operatorCanSubmitSupplementaryMonitoringButCannotReviewIt() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/ledger/operation/5/supplementary", "user"), response, new Object()));

        HttpServletResponse reviewResponse = mock(HttpServletResponse.class);
        when(reviewResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/ledger/operation/supplementary/11/review", "user"), reviewResponse, new Object()));
    }

    @Test
    void operatorCannotChangeWasteStorageCapacity() throws Exception {
        HttpServletRequest request = request("POST", "/api/ledger/waste/inventory/3/capacity", "user");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(new PrintWriter(new StringWriter()));

        assertFalse(interceptor.preHandle(request, response, new Object()));
    }

    @Test
    void operatorCanRecordBackupButCannotApproveRestoreVerification() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/ledger/backup", "user"), response, new Object()));

        HttpServletResponse verifyResponse = mock(HttpServletResponse.class);
        when(verifyResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/ledger/backup/5/verify", "user"), verifyResponse, new Object()));
    }

    @Test
    void analystCanCreateAndExportTasksButCannotExecuteOrEdit() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/task", "analyst"), response, new Object()));
        assertTrue(interceptor.preHandle(
                request("POST", "/api/alarm/21/task", "analyst"), response, new Object()));
        assertTrue(interceptor.preHandle(
                request("POST", "/api/task/export-batch", "analyst"), response, new Object()));

        HttpServletResponse executeResponse = mock(HttpServletResponse.class);
        when(executeResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/task/5/execute", "analyst"), executeResponse, new Object()));

        HttpServletResponse editResponse = mock(HttpServletResponse.class);
        when(editResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("PUT", "/api/project/2", "analyst"), editResponse, new Object()));
    }

    @Test
    void operatorCanCreateAndExecuteButCannotApproveTask() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/task", "user"), response, new Object()));
        assertTrue(interceptor.preHandle(
                request("POST", "/api/task/5/execute", "user"), response, new Object()));

        HttpServletResponse approveResponse = mock(HttpServletResponse.class);
        when(approveResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/task/5/approve", "user"), approveResponse, new Object()));
    }

    @Test
    void onlyAdminCanRegisterUsers() throws Exception {
        HttpServletResponse adminResponse = mock(HttpServletResponse.class);
        assertTrue(interceptor.preHandle(
                request("POST", "/api/auth/register", "admin"), adminResponse, new Object()));

        HttpServletResponse userResponse = mock(HttpServletResponse.class);
        when(userResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/auth/register", "user"), userResponse, new Object()));

        HttpServletResponse analystResponse = mock(HttpServletResponse.class);
        when(analystResponse.getWriter()).thenReturn(new PrintWriter(new StringWriter()));
        assertFalse(interceptor.preHandle(
                request("POST", "/api/auth/register", "analyst"), analystResponse, new Object()));
    }

    private HttpServletRequest request(String method, String uri, String role) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(method);
        when(request.getRequestURI()).thenReturn(uri);
        when(request.getAttribute("role")).thenReturn(role);
        return request;
    }
}
