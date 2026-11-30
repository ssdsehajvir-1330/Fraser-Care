
document.addEventListener("DOMContentLoaded", () => {
    loadProfile();

    document.getElementById("profileForm")
        .addEventListener("submit", updateProfile);

    document.getElementById("passwordForm")
        .addEventListener("submit", changePassword);
});

// Load existing account information
async function loadProfile() {
    const user = await getCurrentUser();

    if (!user) {
        window.location.href = "/login.html";
        return;
    }

    document.getElementById("fullName").value = user.fullName;
    document.getElementById("email").value = user.email;

    document.querySelector("#profileForm button").disabled = false;
    document.querySelector("#passwordForm button").disabled = false;
}

// Display feedback
function showMessage(id, message, success) {
    const element = document.getElementById(id);
    element.textContent = message;
    element.className = success
        ? "message success"
        : "message error";
}

// Send account update requests
async function updateAccount(url, data, messageId) {
    try {
        const csrfResponse = await fetch("/csrf");

        if (!csrfResponse.ok || csrfResponse.redirected) {
            throw new Error("Could not retrieve security token.");
        }

        const csrf = await csrfResponse.json();

        const response = await fetch(url, {
            method: "PUT",
            headers: {
                "Content-Type": "application/json",
                [csrf.headerName]: csrf.token
            },
            body: JSON.stringify(data)
        });

        if (response.redirected || response.status === 401) {
            window.location.href = "/login.html";
            return false;
        }

        showMessage(
            messageId,
            await response.text(),
            response.ok
        );

        return response.ok;

    } catch (error) {
        showMessage(messageId, "Something went wrong.", false);
        return false;
    }
}

// Update full name
async function updateProfile(event) {
    event.preventDefault();

    const success = await updateAccount(
        "/api/account/profile",
        {
            fullName: document.getElementById("fullName").value.trim()
        },
        "profileMessage"
    );

    if (success) {
        await loadProfile();
        await renderSiteNav();
    }
}

// Change password
async function changePassword(event) {
    event.preventDefault();

    const currentPassword =
        document.getElementById("currentPassword").value;

    const newPassword =
        document.getElementById("newPassword").value;

    const confirmPassword =
        document.getElementById("confirmPassword").value;

    if (newPassword !== confirmPassword) {
        showMessage(
            "passwordMessage",
            "New passwords do not match.",
            false
        );
        return;
    }

    const success = await updateAccount(
        "/api/account/password",
        { currentPassword, newPassword, confirmPassword },
        "passwordMessage"
    );

    if (success) {
        document.getElementById("passwordForm").reset();
    }
}
