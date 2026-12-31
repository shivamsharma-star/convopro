/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ["./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        crimson: {
          50: "#fff1f2",
          100: "#ffe4e6",
          500: "#e11d48",
          600: "#be123c",
          700: "#9f1239",
          900: "#4c0519",
        },
        obsidian: {
          900: "#0d0a0c",
          850: "#141014",
          800: "#1c151a",
          700: "#281e24",
        },
      },
    },
  },
  plugins: [],
};
