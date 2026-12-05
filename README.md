# Waste Sorting Guide — Web + Docker

This is a browser version of the Android app. It includes camera/photo input, an image classification demo, sorting suggestions, text-to-speech, and reset.

## Run locally without Docker

Open `index.html` using a local web server (camera access may not work from a `file://` URL). If Python is installed, open PowerShell in this folder and run:

```powershell
python -m http.server 8080
```

Then open `http://localhost:8080`.

## Run with Docker

Install Docker Desktop, open PowerShell in this folder, then run:

```powershell
docker build -t waste-sorting-web .
docker run --rm -p 8080:80 waste-sorting-web
```

Open `http://localhost:8080`. Press Ctrl+C in the PowerShell window to stop it.

## Make a public web link

Docker runs this site on your own computer. To get a public link, the Docker image must be deployed to a container hosting service. Camera access on the public site requires HTTPS. The image model is loaded from jsDelivr when the page opens, so visitors need internet access.

## Note about recognition

The Android app uses Google ML Kit. This web demo uses MobileNet in the browser and maps its image labels to basic sorting suggestions. General image classifiers can misidentify waste. Treat the result as a suggestion and follow local recycling rules.
