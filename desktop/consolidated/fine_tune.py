"""Gated local LoRA candidate training. No automatic model promotion or live trading."""
from __future__ import annotations
import hashlib,json,os,time
from pathlib import Path
LABELS={"SUPPORTS","REJECTS","UNKNOWN"}
def prepare_rows(rows):
    out=[]; days=set(); seen=set(); rejected=0
    for row in rows:
        try:
            ident=row["event_id"]; day=row["independent_day"]; label=row["label"]
            if not isinstance(ident,str) or not ident or ident in seen: raise ValueError()
            if row.get("status")!="VERIFIED" or label not in LABELS: raise ValueError()
            if not isinstance(row.get("source_ids"),list) or not row["source_ids"] or not all(isinstance(x,str) and x for x in row["source_ids"]): raise ValueError()
            if type(row.get("available_at_ms")) is not int or type(row.get("decision_at_ms")) is not int or type(row.get("outcome_at_ms")) is not int: raise ValueError()
            if row["available_at_ms"]>row["decision_at_ms"] or row["outcome_at_ms"]<=row["decision_at_ms"]: raise ValueError()
            if type(row.get("sample_n")) is not int or row["sample_n"]<100 or type(row.get("independent_days")) is not int or row["independent_days"]<20: raise ValueError()
            prompt=row.get("prompt"); answer=row.get("answer")
            if not isinstance(prompt,str) or not prompt.strip() or not isinstance(answer,str) or not answer.strip() or len(prompt)>12000 or len(answer)>6000: raise ValueError()
            seen.add(ident); days.add(day)
            out.append({"text":"### Evidence\n"+prompt.strip()+"\n### Validated outcome\n"+answer.strip(),"event_id":ident,"independent_day":day,"source_ids":row["source_ids"]})
        except (KeyError,TypeError,ValueError): rejected+=1
    return out,{"accepted":len(out),"rejected":rejected,"independent_days":len(days)}
def prepare(home):
    home=Path(home); source=home/"validated_training_examples.jsonl"
    if not source.is_file() or source.is_symlink(): return {"state":"WAITING_FOR_VERIFIED_TRAINING_DATA","accepted":0,"rejected":0}
    rows=[]
    for line in source.read_text(encoding="utf-8").splitlines():
        try: rows.append(json.loads(line))
        except ValueError: continue
    accepted,stats=prepare_rows(rows)
    if stats["accepted"]<100 or stats["independent_days"]<20: return {"state":"INSUFFICIENT_VERIFIED_TRAINING_DATA",**stats}
    folder=home/"models"/"training"; folder.mkdir(parents=True,exist_ok=True); target=folder/"training.jsonl"; temp=target.with_suffix(".tmp")
    temp.write_text("".join(json.dumps(x,ensure_ascii=False)+"\n" for x in accepted),encoding="utf-8"); temp.replace(target)
    manifest={"state":"DATASET_PREPARED_NOT_TRAINED","created_at_ms":int(time.time()*1000),"accepted":stats["accepted"],
        "rejected":stats["rejected"],"independent_days":stats["independent_days"],"training_sha256":hashlib.sha256(target.read_bytes()).hexdigest()}
    (folder/"manifest.json").write_text(json.dumps(manifest,indent=2)); return manifest
def choose_accelerator(torch_module):
    if torch_module.cuda.is_available(): return "cuda"
    mps=getattr(getattr(torch_module,"backends",None),"mps",None)
    if mps is not None and mps.is_available(): return "mps"
    return None
def train_candidate(home,base_model):
    if os.environ.get("PHAYRA_ENABLE_LORA")!="1": return {"state":"WAITING_FOR_EXPLICIT_LORA_OPT_IN"}
    try:
        import torch
        from datasets import load_dataset
        from transformers import AutoModelForCausalLM,AutoTokenizer,Trainer,TrainingArguments,DataCollatorForLanguageModeling
        from peft import LoraConfig,get_peft_model,TaskType
    except ImportError as exc: return {"state":"OPTIONAL_TRAINING_DEPENDENCIES_MISSING","missing":type(exc).__name__}
    device=choose_accelerator(torch)
    if device is None: return {"state":"WAITING_FOR_CUDA_OR_APPLE_MPS","base_model":base_model}
    home=Path(home); dataset_path=home/"models"/"training"/"training.jsonl"
    if not dataset_path.is_file(): return {"state":"WAITING_FOR_PREPARED_DATASET"}
    tokenizer=AutoTokenizer.from_pretrained(base_model,local_files_only=True)
    if tokenizer.pad_token is None: tokenizer.pad_token=tokenizer.eos_token
    model=AutoModelForCausalLM.from_pretrained(base_model,local_files_only=True)
    model.config.use_cache=False
    model=get_peft_model(model,LoraConfig(task_type=TaskType.CAUSAL_LM,r=8,lora_alpha=16,lora_dropout=0.05,target_modules=["q_proj","v_proj"]))
    dataset=load_dataset("json",data_files=str(dataset_path))["train"]
    tokenized=dataset.map(lambda x:tokenizer(x["text"],truncation=True,max_length=768),batched=True,remove_columns=dataset.column_names)
    target=home/"models"/"candidates"/("lora-"+str(int(time.time())))
    args=TrainingArguments(output_dir=str(target),num_train_epochs=1,per_device_train_batch_size=1,gradient_accumulation_steps=4,
        learning_rate=2e-4,logging_steps=10,save_strategy="epoch",report_to=[],fp16=(device=="cuda"),bf16=False,
        use_mps_device=(device=="mps"),dataloader_pin_memory=(device=="cuda"),gradient_checkpointing=True,save_total_limit=1)
    trainer=Trainer(model=model,args=args,train_dataset=tokenized,data_collator=DataCollatorForLanguageModeling(tokenizer=tokenizer,mlm=False))
    trainer.train(); model.save_pretrained(target); tokenizer.save_pretrained(target)
    manifest={"state":"CANDIDATE_TRAINED_NOT_PROMOTED","base_model":base_model,"created_at_ms":int(time.time()*1000),
              "candidate_path":str(target),"accelerator":device,"promotion":"Requires identical held-out LLM benchmark and human approval."}
    (target/"candidate-manifest.json").write_text(json.dumps(manifest,indent=2)); return manifest
def prepare_and_train(home):
    report=prepare(home); base=os.environ.get("PHAYRA_BASE_MODEL","").strip()
    if report.get("state")=="DATASET_PREPARED_NOT_TRAINED" and base: report={**report,"training":train_candidate(home,base)}
    elif report.get("state")=="DATASET_PREPARED_NOT_TRAINED": report={**report,"training":{"state":"DATASET_PREPARED_WAITING_FOR_BASE_MODEL"}}
    home=Path(home); target=home/"fine_tune_latest.json"; temp=target.with_suffix(".tmp")
    temp.write_text(json.dumps(report,indent=2,ensure_ascii=False)); temp.replace(target)
    return report
