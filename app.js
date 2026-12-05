const URL = 'https://teachablemachine.withgoogle.com/models/RJg9xHnSB/';
const video = document.querySelector('#camera');
const canvas = document.querySelector('#capture');
const result = document.querySelector('#result');
const status = document.querySelector('#modelStatus');
const cameraButton = document.querySelector('#cameraButton');
const scanButton = document.querySelector('#scanButton');
const placeholder = document.querySelector('#placeholder');
let model = null;
let stream = null;
let locked = false;

(async function loadModel() {
  try {
    model = await tmImage.load(URL + 'model.json', URL + 'metadata.json');
    status.textContent = 'Your waste model is ready. Start the camera or choose a photo.';
    scanButton.disabled = false;
  } catch (error) {
    status.textContent = 'Could not load your model. Check the model link and internet connection, then refresh.';
    console.error(error);
  }
})();

cameraButton.addEventListener('click', async () => {
  if (stream) {
    stream.getTracks().forEach(track => track.stop());
    stream = null;
    video.srcObject = null;
    placeholder.hidden = false;
    cameraButton.textContent = 'Start camera';
    return;
  }
  try {
    stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
    video.srcObject = stream;
    placeholder.hidden = true;
    cameraButton.textContent = 'Stop camera';
  } catch (error) {
    status.textContent = 'Camera permission was not granted or no camera is available. You can choose a photo instead.';
  }
});

scanButton.addEventListener('click', async () => {
  if (!model || !stream || locked) return;
  canvas.width = video.videoWidth;
  canvas.height = video.videoHeight;
  canvas.getContext('2d').drawImage(video, 0, 0);
  await classify(canvas);
});

document.querySelector('#photoInput').addEventListener('change', async event => {
  const file = event.target.files?.[0];
  if (!file || !model) return;
  const image = new Image();
  image.onload = async () => { await classify(image); URL.revokeObjectURL(image.src); };
  image.src = URL.createObjectURL(file);
});

async function classify(image) {
  locked = true;
  status.textContent = 'Checking the item…';
  try {
    const predictions = await model.predict(image);
    predictions.sort((a, b) => b.probability - a.probability);
    const best = predictions[0];
    status.textContent = `Model result: ${best.className} (${Math.round(best.probability * 100)}%)`;
    result.textContent = wasteMessage(best);
  } catch (error) {
    result.textContent = 'Could not identify the item. Try another angle or choose a clearer photo.';
    status.textContent = 'Image scan did not finish.';
    console.error(error);
  } finally { locked = false; }
}

function wasteMessage(prediction) {
  if (!prediction || prediction.probability < 0.40) return 'Not sure what this item is. Try a clearer photo with one item in view.';
  const label = prediction.className.trim();
  const key = label.toLowerCase();
  if (key.includes('banana')) return `${label}\nBin: Compost / organic waste, where accepted.\nTip: Check your local composting rules.`;
  if (key.includes('vegetable') || key.includes('organic')) return `${label}\nBin: Compost / organic waste, where accepted.\nTip: Check your local composting rules.`;
  if (key.includes('paper') || key.includes('cardboard')) return `${label}\nBin: Paper/cardboard recycling, where accepted.\nTip: Keep it clean and dry.`;
  if (key.includes('plastic')) return `${label}\nBin: Plastic recycling, where accepted.\nTip: Empty and rinse it; local rules vary.`;
  if (key.includes('glass')) return `${label}\nBin: Glass recycling, where accepted.\nTip: Empty it and handle carefully.`;
  if (key.includes('metal') || key.includes('steel') || key.includes('iron') || key.includes('silver') || key.includes('can')) return `${label}\nBin: Metal recycling, where accepted.\nTip: Empty it and follow local recycling rules.`;
  if (key.includes('other')) return `${label}\nThis item is outside the supported types. Check your local disposal guidance.`;
  return `Detected: ${label}\nThis label has no sorting suggestion yet. Check your local disposal guidance.`;
}

document.querySelector('#speakButton').addEventListener('click', () => {
  if (!('speechSynthesis' in window)) { status.textContent = 'Speech output is not supported by this browser.'; return; }
  speechSynthesis.cancel();
  speechSynthesis.speak(new SpeechSynthesisUtterance(result.textContent));
});

document.querySelector('#resetButton').addEventListener('click', () => {
  result.textContent = 'Show one waste item clearly to the camera.';
  status.textContent = model ? 'Your waste model is ready. Start the camera or choose a photo.' : 'Loading your waste model…';
});
