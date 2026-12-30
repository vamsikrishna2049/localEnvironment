let jwtToken = "";

const setStatus = (msg) => {
  document.getElementById("statusMsg").textContent = msg;
};

const createCell = (value) => {
  const td = document.createElement("td");
  td.textContent = String(value ?? "");
  return td;
};

const parseJsonSafe = async (res) => {
  const contentType = res.headers.get("content-type") || "";
  if (!contentType.includes("application/json")) {
    return null;
  }
  try {
    return await res.json();
  } catch {
    return null;
  }
};

const clearSession = (reason) => {
  jwtToken = "";
  const badge = document.getElementById("authBadge");
  badge.textContent = "Not Authenticated";
  badge.className = "badge warn";
  document.getElementById("logoutBtn").hidden = true;
  document.getElementById("ordersBody").replaceChildren();
  if (reason) {
    setStatus(reason);
  }
};

const initDevSwaggerLinks = () => {
  const isLocal = ["localhost", "127.0.0.1"].includes(window.location.hostname);
  if (!isLocal) {
    return;
  }
  const container = document.getElementById("headerLinks");
  for (const [label, href] of [
    ["Inventory Swagger", "/inventory/swagger-ui.html"],
    ["Order Swagger", "/orders/swagger-ui.html"]
  ]) {
    const a = document.createElement("a");
    a.href = href;
    a.textContent = label;
    container.appendChild(a);
  }
};

async function login() {
  const username = document.getElementById("username").value.trim();
  const password = document.getElementById("password").value;
  if (!username || !password) {
    setStatus("Username and password are required.");
    return;
  }
  try {
    const res = await fetch("/api/v1/auth/local-login", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ username, password })
    });
    const data = await parseJsonSafe(res);
    if (!res.ok || !data || !data.token) {
      setStatus("Login failed: " + ((data && data.error) || ("HTTP " + res.status)));
      return;
    }
    jwtToken = data.token;
    document.getElementById("password").value = "";
    const badge = document.getElementById("authBadge");
    badge.textContent = "Authenticated (" + username + ")";
    badge.className = "badge ok";
    document.getElementById("logoutBtn").hidden = false;
    setStatus("Signed in with roles: " + (data.roles || []).join(", "));
    await Promise.all([loadInventory(), loadOrders()]);
  } catch (err) {
    setStatus("Login network error: " + err.message);
  }
}

async function loadInventory() {
  try {
    const res = await fetch("/api/v1/inventory");
    const items = await parseJsonSafe(res);
    if (!res.ok || !Array.isArray(items)) {
      setStatus("Failed to load inventory: HTTP " + res.status);
      return;
    }
    const tbody = document.getElementById("invBody");
    tbody.replaceChildren();
    for (const item of items) {
      const tr = document.createElement("tr");
      tr.appendChild(createCell(item.sku));
      tr.appendChild(createCell(item.name));
      tr.appendChild(createCell(item.availableQty));
      tr.appendChild(createCell(item.reservedQty));
      tr.appendChild(createCell((item.unitPriceCents / 100).toFixed(2)));
      tbody.appendChild(tr);
    }
  } catch (err) {
    setStatus("Inventory network error: " + err.message);
  }
}

async function loadOrders() {
  if (!jwtToken) {
    return;
  }
  try {
    const res = await fetch("/api/v1/orders", {
      headers: { Authorization: "Bearer " + jwtToken }
    });
    if (res.status === 401) {
      clearSession("Session expired. Please sign in again.");
      return;
    }
    const orders = await parseJsonSafe(res);
    if (!res.ok || !Array.isArray(orders)) {
      setStatus("Failed to load orders: HTTP " + res.status);
      return;
    }
    const tbody = document.getElementById("ordersBody");
    tbody.replaceChildren();
    for (const o of orders) {
      const tr = document.createElement("tr");
      tr.appendChild(createCell(o.id));
      tr.appendChild(createCell(o.ownerSubject));
      tr.appendChild(createCell(o.customerEmail));
      tr.appendChild(createCell(o.sku));
      tr.appendChild(createCell(o.quantity));
      tr.appendChild(createCell((o.totalPriceCents / 100).toFixed(2)));
      tr.appendChild(createCell(o.status));
      const actionTd = document.createElement("td");
      if (o.status === "CONFIRMED") {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "danger";
        btn.textContent = "Cancel";
        btn.addEventListener("click", () => cancelOrder(o.id));
        actionTd.appendChild(btn);
      } else {
        actionTd.textContent = "-";
      }
      tr.appendChild(actionTd);
      tbody.appendChild(tr);
    }
  } catch (err) {
    setStatus("Orders network error: " + err.message);
  }
}

const generateIdempotencyKey = () => {
  if (typeof crypto !== "undefined" && crypto.randomUUID) {
    return crypto.randomUUID();
  }
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  return "ord-" + Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
};

async function createOrder(e) {
  e.preventDefault();
  if (!jwtToken) {
    setStatus("Please sign in first.");
    return;
  }
  const payload = {
    customerEmail: document.getElementById("customerEmail").value.trim(),
    sku: document.getElementById("orderSku").value.trim(),
    quantity: Number(document.getElementById("orderQty").value)
  };
  try {
    const res = await fetch("/api/v1/orders", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer " + jwtToken,
        "Idempotency-Key": generateIdempotencyKey()
      },
      body: JSON.stringify(payload)
    });
    if (res.status === 401) {
      clearSession("Session expired. Please sign in again.");
      return;
    }
    const body = await parseJsonSafe(res);
    if (!res.ok) {
      setStatus("Order error: " + ((body && body.error) || ("HTTP " + res.status)));
      return;
    }
    setStatus("Order #" + (body ? body.id : "?") + " confirmed!");
    await Promise.all([loadInventory(), loadOrders()]);
  } catch (err) {
    setStatus("Order network error: " + err.message);
  }
}

async function cancelOrder(id) {
  try {
    const res = await fetch(`/api/v1/orders/${encodeURIComponent(id)}/cancel`, {
      method: "PATCH",
      headers: { Authorization: "Bearer " + jwtToken }
    });
    if (res.status === 401) {
      clearSession("Session expired. Please sign in again.");
      return;
    }
    if (res.ok) {
      setStatus("Order #" + id + " cancelled and stock released.");
      await Promise.all([loadInventory(), loadOrders()]);
    } else {
      const body = await parseJsonSafe(res);
      setStatus("Cancel failed: " + ((body && body.error) || ("HTTP " + res.status)));
    }
  } catch (err) {
    setStatus("Cancel network error: " + err.message);
  }
}

document.getElementById("loginBtn").addEventListener("click", login);
document.getElementById("logoutBtn").addEventListener("click", () => clearSession("Signed out."));
document.getElementById("refreshInvBtn").addEventListener("click", loadInventory);
document.getElementById("refreshOrdersBtn").addEventListener("click", loadOrders);
document.getElementById("orderForm").addEventListener("submit", createOrder);
initDevSwaggerLinks();
loadInventory();
