let accessToken = null;
let refreshToken = null;
let selectedPurchaseId = null;

const byId = (id) => document.getElementById(id);
const resultBox = byId("result");

function showResult(status, payload) {
    const lines = [`HTTP ${status}`];
    if (payload && typeof payload === "object") {
        if (payload.code) lines.push(`code: ${payload.code}`);
        if (payload.message) lines.push(`message: ${payload.message}`);
        if (payload.correlationId) lines.push(`correlationId: ${payload.correlationId}`);
        if (payload.status) lines.push(`purchase status: ${payload.status}`);
        if (payload.id) lines.push(`purchase id: ${payload.id}`);
        if (payload.businessKey) lines.push(`business key: ${payload.businessKey}`);
        if (payload.accessToken) lines.push("authentication tokens issued");
        if (!payload.code && !payload.status && !payload.accessToken) {
            lines.push(JSON.stringify(payload, null, 2));
        }
    } else if (payload) {
        lines.push(String(payload));
    }
    resultBox.textContent = lines.join("\n");
}

async function readPayload(response) {
    try { return await response.json(); }
    catch (_) { return null; }
}

async function apiRequest(path, options = {}, allowRefresh = true) {
    const headers = new Headers(options.headers || {});
    headers.set("X-Correlation-Id", crypto.randomUUID());
    if (options.body) headers.set("Content-Type", "application/json");
    if (accessToken) headers.set("Authorization", `Bearer ${accessToken}`);

    let response = await fetch(path, { ...options, headers });
    let payload = await readPayload(response);

    if (response.status === 401 && allowRefresh && refreshToken && !path.startsWith("/api/v1/auth/")) {
        const refreshResponse = await fetch("/api/v1/auth/refresh", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ refreshToken })
        });
        const newTokens = await readPayload(refreshResponse);

        if (refreshResponse.ok) {
            accessToken = newTokens.accessToken;
            refreshToken = newTokens.refreshToken;
            headers.set("Authorization", `Bearer ${accessToken}`);
            response = await fetch(path, { ...options, headers });
            payload = await readPayload(response);
        } else {
            accessToken = null;
            refreshToken = null;
        }
    }

    showResult(response.status, payload);
    return { response, payload };
}

async function acceptSession(payload) {
    accessToken = payload.accessToken;
    refreshToken = payload.refreshToken;
    byId("password").value = "";

    const { response, payload: identity } = await apiRequest("/api/me", {}, false);
    if (!response.ok) {
        accessToken = null;
        refreshToken = null;
        return;
    }

    byId("identity-name").textContent = identity.username;
    byId("identity-roles").textContent = (identity.authorities || []).join(", ");
    byId("identity-expiry").textContent = `${Math.floor(payload.expiresIn / 60)} minutes`;
    byId("login-panel").classList.add("hidden");
    byId("session-panel").classList.remove("hidden");
    byId("workflow-panel").classList.remove("hidden");
}

byId("login-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    accessToken = null;
    refreshToken = null;
    const { response, payload } = await apiRequest("/api/v1/auth/login", {
        method: "POST",
        body: JSON.stringify({ username: byId("username").value, password: byId("password").value })
    }, false);
    if (response.ok) await acceptSession(payload);
});

byId("register-button").addEventListener("click", async () => {
    accessToken = null;
    refreshToken = null;
    const { response, payload } = await apiRequest("/api/v1/auth/register", {
        method: "POST",
        body: JSON.stringify({ username: byId("username").value, password: byId("password").value })
    }, false);
    if (response.ok) await acceptSession(payload);
});

byId("create-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const { response, payload } = await apiRequest("/api/v1/purchases", {
        method: "POST",
        body: JSON.stringify({
            businessKey: byId("business-key").value,
            title: byId("product-title").value
        })
    });
    if (response.ok) {
        selectedPurchaseId = payload.id;
        byId("purchase-id").textContent = selectedPurchaseId;
    }
});

byId("read-button").addEventListener("click", async () => {
    if (!selectedPurchaseId) {
        resultBox.textContent = "Select a purchase first by creating one.";
        return;
    }
    await apiRequest(`/api/v1/purchases/${selectedPurchaseId}`);
});

byId("submit-button").addEventListener("click", async () => {
    if (!selectedPurchaseId) {
        resultBox.textContent = "Create or select a purchase first.";
        return;
    }
    await apiRequest(`/api/v1/purchases/${selectedPurchaseId}/submit`, { method: "POST" });
});

byId("approve-button").addEventListener("click", async () => {
    if (!selectedPurchaseId) {
        resultBox.textContent = "Create or select a purchase first.";
        return;
    }
    const { response } = await apiRequest(`/api/v1/purchases/${selectedPurchaseId}/approve`, { method: "POST" });
    if (response.status === 403) {
        resultBox.textContent += "\nThe purchase row was not changed. Sign in as MANAGER to approve it.";
    }
});

byId("logout-button").addEventListener("click", async () => {
    if (refreshToken) {
        await fetch("/api/v1/auth/logout", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ refreshToken })
        });
    }
    accessToken = null;
    refreshToken = null;
    byId("identity-name").textContent = "—";
    byId("identity-roles").textContent = "—";
    byId("session-panel").classList.add("hidden");
    byId("workflow-panel").classList.add("hidden");
    byId("login-panel").classList.remove("hidden");
    resultBox.textContent = "Logged out. The refresh token has been revoked.";
});
