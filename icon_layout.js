(() => {
    if (location.origin !== "https://chat.narez.xyz" ||
        document.getElementById("margy-android-icon-layout")) return;

    const style = document.createElement("style");
    style.id = "margy-android-icon-layout";
    style.textContent = `
        span.icon[aria-hidden="true"] {
            display: inline-flex;
            align-items: center;
            justify-content: center;
            overflow: clip;
            overflow-clip-margin: 0.12em;
            -webkit-text-size-adjust: none;
            text-size-adjust: none;
        }

        @media (max-width: 759px) {
            .bar .nav-item .nav-pill.press {
                padding: 4px;
                margin: -4px;
            }
        }
    `;
    document.head.appendChild(style);
})();
