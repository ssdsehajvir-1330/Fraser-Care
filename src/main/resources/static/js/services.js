const servicesList = document.getElementById("servicesList");
const servicesMessage = document.getElementById("servicesMessage");

function createServiceDetail(title, description) {
    const detail = document.createElement("div");
    detail.className = "service-detail";

    const heading = document.createElement("h4");
    heading.textContent = title;

    const paragraph = document.createElement("p");
    paragraph.textContent = description || "Information not available.";

    detail.append(heading, paragraph);

    return detail;
}

function createServiceCard(service) {
    const card = document.createElement("article");
    card.className = "service-card";

    const name = document.createElement("h3");
    name.textContent = service.name;

    const duration = document.createElement("span");
    duration.className = "service-duration";
    duration.textContent = `${service.durationMinutes} minutes`;

    const description = document.createElement("p");
    description.className = "service-description";
    description.textContent = service.description || "No description available.";

    const whoItsFor = createServiceDetail(
        "Who it's for",
        service.whoItsFor
    );

    const whatToBring = createServiceDetail(
        "What to bring",
        service.whatToBring
    );

    const bookButton = document.createElement("a");
    bookButton.className = "service-book-button";
    bookButton.href = `/?serviceId=${encodeURIComponent(service.serviceId)}#booking`;
    bookButton.textContent = "Book This";

    card.append(
        name,
        duration,
        description,
        whoItsFor,
        whatToBring,
        bookButton
    );

    return card;
}

async function loadPharmacyServices() {
    try {
        const response = await fetch("/api/pharmacy-services", {
            headers: {
                Accept: "application/json"
            }
        });

        if (!response.ok) {
            throw new Error("Unable to retrieve pharmacy services.");
        }

        if (!response.headers.get("content-type")?.includes("application/json")) {
            throw new Error("Unable to load pharmacy services. Please log in.");
        }

        const services = await response.json();
        const activeServices = services.filter(service => service.active);

        servicesList.replaceChildren();

        if (activeServices.length === 0) {
            servicesMessage.textContent =
                "No pharmacy services are currently available.";
            return;
        }

        activeServices.forEach(service => {
            servicesList.appendChild(createServiceCard(service));
        });

        servicesMessage.textContent = "";

    } catch (error) {
        servicesMessage.textContent = error.message;
        servicesMessage.classList.add("error");
    }
}

loadPharmacyServices();