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
        if (!payload.code && !payload.status) lines.push(JSON.stringify(payload, null, 2));
    } else if (payload) {
        lines.push(String(payload));
    }
    resultBox.textContent = lines.join("\n");
}

async function readJson(response) {
    try { return await response.json(); }
    catch (_) { return null; }
}

async function refreshTokens() {
    if (!refreshToken) return false;

    const response = await fetch("/api/v1/auth/refresh", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refreshToken })
    });
    const payload = await readJson(response);

    if (!response.ok) {
        accessToken = null;
        refreshToken = null;
        return false;
    }

    accessToken = payload.accessToken;
    refreshToken = payload.refreshToken;
    return true;
}

async function apiRequest(path, options = {}, allowRefresh = true) {
    const send = () => {
        const headers = new Headers(options.headers || {});
        headers.set("X-Correlation-Id", crypto.randomUUID());
        if (options.body) headers.set("Content-Type", "application/json");
        if (accessToken && !path.startsWith("/api/v1/auth/")) {
            headers.set("Authorization", `Bearer ${accessToken}`);
        }
        return fetch(path, { ...options, headers });
    };

    let response = await send();
    let payload = await readJson(response);

    if (response.status === 401 && allowRefresh && refreshToken
            && !path.startsWith("/api/v1/auth/")) {
        if (await refreshTokens()) {
            response = await send();
            payload = await readJson(response);
        } else {
            showResult(401, { message: "Session expired. Please sign in again." });
            showLogin();
            return { response, payload };
        }
    }

    showResult(response.status, payload);
    return { response, payload };
}

function clearSession() {
    accessToken = null;
    refreshToken = null;
    byId("identity-name").textContent = "—";
    byId("identity-roles").textContent = "—";
    byId("session-panel").classList.add("hidden");
    byId("workflow-panel").classList.add("hidden");
    byId("login-panel").classList.remove("hidden");
}

function showLogin() {
    clearSession();
}

async function establishSession(payload) {
    accessToken = payload.accessToken;
    refreshToken = payload.refreshToken;
    byId("password").value = "";

    const { response, payload: identity } = await apiRequest("/api/me", {}, false);
    if (!response.ok) {
        clearSession();
        return;
    }

    byId("identity-name").textContent = identity.username;
    byId("identity-roles").textContent = (identity.authorities || []).join(", ");
    byId("identity-expiry").textContent = `${Math.floor(payload.expiresIn / 60)} minutes`;
    byId("login-panel").classList.add("hidden");
    byId("session-panel").classList.remove("hidden");
    byId("workflow-panel").classList.remove("hidden");
}

async function authenticate(path) {
    const username = byId("username").value;
    const password = byId("password").value;
    const { response, payload } = await apiRequest(path, {
        method: "POST",
        body: JSON.stringify({ username, password })
    }, false);
    if (response.ok) await establishSession(payload);
}

byId("login-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    await authenticate("/api/v1/auth/login");
});

byId("register-button").addEventListener("click", async () => {
    await authenticate("/api/v1/auth/register");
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
        await apiRequest("/api/v1/auth/logout", {
            method: "POST",
            body: JSON.stringify({ refreshToken })
        }, false);
    }
    clearSession();
    resultBox.textContent = "Logged out. The refresh token has been revoked.";
});
