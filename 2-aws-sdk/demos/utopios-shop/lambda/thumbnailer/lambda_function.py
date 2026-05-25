"""
Lambda thumbnailer.

Reçoit : { "bucket": "...", "key": "...", "width": 200 }
Génère un thumbnail et l'uploade dans utopios-shop-thumbs-...

Configuration :
- Runtime : python3.12
- Handler : lambda_function.handler
- Variable d'env BUCKET_THUMBS : nom du bucket destination
- Mémoire : 512 Mo, Timeout : 30s
"""

import io
import logging
import os
import boto3
from PIL import Image

log = logging.getLogger()
log.setLevel(logging.INFO)

s3 = boto3.client("s3")
BUCKET_THUMBS = os.environ.get("BUCKET_THUMBS")


def handler(event, context):
    log.info("Event reçu : %s", event)

    bucket = event["bucket"]
    key = event["key"]
    width = int(event.get("width", 200))

    # 1. Télécharger l'original
    response = s3.get_object(Bucket=bucket, Key=key)
    original_bytes = response["Body"].read()

    # 2. Générer le thumbnail
    img = Image.open(io.BytesIO(original_bytes))
    ratio = width / img.width
    height = int(img.height * ratio)
    img.thumbnail((width, height))

    # 3. Sérialiser en bytes
    out_buffer = io.BytesIO()
    fmt = img.format if img.format in ("JPEG", "PNG") else "JPEG"
    img.save(out_buffer, format=fmt)
    out_buffer.seek(0)

    # 4. Uploader le thumbnail
    thumb_key = key.replace("/", "/thumb_")
    s3.put_object(
        Bucket=BUCKET_THUMBS,
        Key=thumb_key,
        Body=out_buffer.getvalue(),
        ContentType=response.get("ContentType", "image/jpeg"),
        Metadata={"source-bucket": bucket, "source-key": key},
    )

    log.info("Thumbnail créé : s3://%s/%s", BUCKET_THUMBS, thumb_key)

    return {
        "thumbnailKey": thumb_key,
        "thumbnailBucket": BUCKET_THUMBS,
        "width": img.width,
        "height": img.height,
    }
