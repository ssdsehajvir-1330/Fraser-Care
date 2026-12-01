
document.addEventListener("DOMContentLoaded", () => {
    document.getElementById("customerSearchForm")
        .addEventListener("submit", searchCustomers);
});

// Retrieve data from the backend
async function fetchData(url) {
    const response = await fetch(url);

    if (response.redirected || response.status === 401) {
        window.location.href = "/login.html";
        throw new Error("Please log in.");
    }

    if (response.status === 403) {
        throw new Error("Staff access required.");
    }

    if (response.status === 404) {
        throw new Error("Customer not found.");
    }

    if (!response.ok) {
        throw new Error("Unable to retrieve information.");
    }

    return await response.json();
}

// Search customers by name or email
async function searchCustomers(event) {
    event.preventDefault();

    const query = document.getElementById("searchQuery")
        .value.trim();

    const results = document.getElementById("searchResults");
    const message = document.getElementById("searchMessage");
    const button = event.currentTarget.querySelector("button");

    results.replaceChildren();
    document.getElementById("customerDetails").hidden = true;
    document.getElementById("detailsMessage").textContent = "";

    if (!query) {
        message.textContent = "Please enter a name or email.";
        return;
    }

    button.disabled = true;
    message.textContent = "Searching...";

    try {
        const customers = await fetchData(
            "/api/staff/customers?query=" +
            encodeURIComponent(query)
        );

        if (customers.length === 0) {
            message.textContent = "No matching customers found.";
            return;
        }

        message.textContent =
            `${customers.length} customer(s) found.`;

        customers.forEach(customer => {

            const row = document.createElement("div");
            row.className = "customer-result";

            const info = document.createElement("div");

            const name = document.createElement("strong");
            name.textContent = customer.fullName || customer.email;

            const email = document.createElement("p");
            email.className = "muted";
            email.textContent = customer.email;

            info.append(name, email);

            const viewButton = document.createElement("button");
            viewButton.type = "button";
            viewButton.className = "primary-button";
            viewButton.textContent = "View Details";

            viewButton.addEventListener("click", () => {
                loadCustomerDetails(customer.customerId);
            });

            row.append(info, viewButton);
            results.appendChild(row);
        });

    } catch (error) {
        message.textContent = error.message;
    } finally {
        button.disabled = false;
    }
}

// Load selected customer's information
let detailRequest = 0;

async function loadCustomerDetails(customerId) {
    const request = ++detailRequest;

    const details = document.getElementById("customerDetails");
    const message = document.getElementById("detailsMessage");

    details.hidden = true;
    message.textContent = "Loading customer details...";

    try {
        const data = await fetchData(
            `/api/staff/customers/${customerId}`
        );

        if (request !== detailRequest) return;

        document.getElementById("customerName").textContent =
            data.customer.fullName || data.customer.email;

        document.getElementById("customerEmail").textContent =
            data.customer.email;

        renderTable(
            "customerAppointments",
            ["Service", "Date", "Start Time", "End Time", "Status"],
            data.appointments.map(a => [
                a.serviceName,
                formatDate(a.appointmentDate),
                formatTime(a.startTime),
                formatTime(a.endTime),
                a.status
            ])
        );

        renderTable(
            "customerWaitlists",
            ["Service", "Date", "Start Time", "Position", "Status"],
            data.waitlists
                .filter(w => !isPast(w.appointmentDate, w.startTime))
                .map(w => [
                    w.serviceName,
                    formatDate(w.appointmentDate),
                    formatTime(w.startTime),
                    w.queuePosition,
                    w.status
                ])
        );

        renderTable(
            "customerPickups",
            ["Item Name", "Created At", "Ready By", "Status"],
            data.pickups.map(p => [
                p.itemName,
                formatDateTime(p.createdAt),
                formatDateTime(p.readyBy),
                p.status
            ])
        );

        details.hidden = false;
        message.textContent = "";

    } catch (error) {
        if (request !== detailRequest) return;
        message.textContent = error.message;
    }
}

// Format pickup dates consistently with pickups.js
function formatDateTime(value) {
    if (!value) {
        return "-";
    }

    return new Date(value).toLocaleString("en-CA", {
        dateStyle: "medium",
        timeStyle: "short"
    });
}

// Show dates like "Jun 16, 2027"
function formatDate(value) {
    if (!value) {
        return "-";
    }

    const [year, month, day] = value.split("-").map(Number);
    return new Date(year, month - 1, day).toLocaleDateString("en-CA", { dateStyle: "medium" });
}

// Show times like "9:15 a.m."
function formatTime(value) {
    if (!value) {
        return "-";
    }

    const [hours, minutes] = value.split(":").map(Number);
    return new Date(2000, 0, 1, hours, minutes).toLocaleTimeString("en-CA", { timeStyle: "short" });
}

// True if the slot has already started
function isPast(date, time) {
    const [year, month, day] = date.split("-").map(Number);
    const [hours, minutes] = time.split(":").map(Number);
    return new Date(year, month - 1, day, hours, minutes) <= new Date();
}

// Reusable table renderer
function renderTable(containerId, headers, rows) {
    const container = document.getElementById(containerId);
    container.replaceChildren();

    if (rows.length === 0) {
        const empty = document.createElement("p");
        empty.className = "muted";
        empty.textContent = "No records found.";
        container.appendChild(empty);
        return;
    }

    const table = document.createElement("table");
    const thead = document.createElement("thead");
    const tbody = document.createElement("tbody");
    const headerRow = document.createElement("tr");

    headers.forEach(header => {
        const th = document.createElement("th");
        th.textContent = header;
        headerRow.appendChild(th);
    });

    thead.appendChild(headerRow);

    rows.forEach(row => {
        const tr = document.createElement("tr");

        row.forEach((value, i) => {
            const td = document.createElement("td");

            if (headers[i] === "Status" && value) {
                const badge = document.createElement("span");
                badge.className = "customer-status " + String(value).toLowerCase();
                badge.textContent = String(value).replace("_", " ");
                td.appendChild(badge);
            } else {
                td.textContent = value ?? "—";
            }

            tr.appendChild(td);
        });

        tbody.appendChild(tr);
    });

    table.append(thead, tbody);
    container.appendChild(table);
}
