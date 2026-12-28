# PlayTime

Welcome to **PlayTime**!
PlayTime is designed for Minecraft servers, allowing users to effortlessly track their playtime. Not only can players check their own playtime, but they can also see the playtime of other users.

## Features

### 📊 User Playtime Tracking

- **Total Playtime Recording**: Each player’s playtime is automatically recorded, allowing you to keep tabs on your gaming journey.
- **Personal Stats**: Players can check their own playtime statistics anytime, gaining insights into their engagement with the server.

### 🏆 Leaderboard of Top Players

- **Dynamic Leaderboard**: A leaderboard showcasing the top players based on their playtime is generated and updated automatically.
- **Easy Navigation**: With pagination, navigating the leaderboard is simple and user-friendly, even for large communities!

### ⚙️ Customizable Commands

- **Configurable Features**: Server owners can customize commands in the `config.yml` file, enabling or disabling features and adjusting permission nodes.
- **Permission Protected**: Commands are protected with permission checks to ensure that only authorized players can access the leaderboard.

### 💬 User-Friendly Messaging

- **Color-Coded Chat**: Messages are displayed in chat using Minecraft's built-in color coding, making them easy to read and engaging.
- **Immediate Feedback**: Players receive clear responses for invalid inputs, ensuring a smooth interaction with the plugin.

### 🛠️ Configurable Settings

- **Tailored Experience**: Server owners can adjust settings such as command permissions, pagination size, and display formats right from the configuration file, allowing for a custom fit for any server.

### 🌍 Translated Messages

- **Automatic Language Translation**: Messages are automatically translated based on the user's language settings.
- **Console Language Options**: Easily set the console language in the configuration file.

### 🗄️ Database Support

Flat-file storage is the default. To use a database, set `database.enabled: true` and
select `MySQL` or `SQLite` in `plugins/PlayTime/config.yml`. Configure the MySQL
credentials and database name, or the SQLite file name, then restart the server.
Database drivers are loaded only when database storage is enabled. PlayTime
first uses a driver available to the plugin from the server (Paper includes
SQLite). If the selected driver is unavailable, PlayTime downloads that driver
from Maven Central into `plugins/PlayTime/lib` and verifies its checksum. Later
starts reuse the verified file, so an internet connection is only needed for
the initial download or to replace an invalid cache.

Database and flat-file records are separate and are not automatically migrated.
Back up and transfer existing data yourself before switching. If the database
cannot connect at startup, PlayTime logs the error and uses flat files for that
session without changing the saved configuration. Changes made to one store are
not copied to the other.

The plugin targets Java 11 bytecode and Minecraft 1.18.2 or newer. Paper
1.18.2 requires Java 17, while Paper 26.1 and later require Java 25.
On Java 25, SQLite may emit a JVM native-access warning; adding
`--enable-native-access=ALL-UNNAMED` to the server's JVM arguments suppresses
that warning.

## Bug Reporting and Suggestions

Your feedback is essential for the ongoing development of PlayTime! If you have suggestions for new features, encounter any bugs, or have general inquiries, please reach out. We want to hear from you!

## Contact Me

Feel free to connect with me:

- **Website**: [ryan-simms.com](https://www.ryan-simms.com/)
- **Discord**: [Join me on Discord](https://discordapp.com/users/208345026340585473/)

## Special Thanks

A huge thank you to the players from [Koinotita Gaming](https://discord.gg/hEHeTbc), especially:

- Siphayeur
- schildkroet05
- sylfori (Chaos)
- L.E.S.F!

## Future Updates

Stay tuned for upcoming features, including:

- **GUI Menu**: Add a GUI menu for players

## Donations

All donations are greatly appreciated but these are not mandatory whatsoever. Donate [here](https://www.paypal.com/donate/?hosted_button_id=LY743CZEZXEVL).

---

Enjoy your playtime, and happy gaming! 🎉
